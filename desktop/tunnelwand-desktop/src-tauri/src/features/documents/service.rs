use crate::features::documents::domain::ScannedDocument;
use printpdf::{Image, ImageTransform, Mm, PdfDocument};
use sqlx::SqlitePool;
use std::path::{Path, PathBuf};

// What one phone can make the desktop store or decode.
pub const MAX_DOCUMENTS_PER_DEVICE: i64 = 500;
pub const MAX_BYTES_PER_DEVICE: i64 = 1024 * 1024 * 1024;
pub const MAX_PAGES_PER_MERGE: usize = 50;
pub const MAX_PENDING_MERGES_PER_DEVICE: i64 = 2;
pub const MAX_TITLE_CHARS: usize = 200;
/// A 50 megapixel page is far beyond any phone scan.
const MAX_PAGE_PIXELS: u64 = 50_000_000;
/// Decoding pages is memory-hungry, so merges run one at a time.
static MERGE_SLOT: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(1);

fn clip_title(title: &str) -> String {
    title
        .chars()
        .filter(|c| !c.is_control())
        .take(MAX_TITLE_CHARS)
        .collect()
}

/// Read from the header, so a tiny file claiming enormous dimensions is
/// refused without being decoded.
pub fn page_is_reasonable(bytes: &[u8]) -> bool {
    printpdf::image_crate::io::Reader::new(std::io::Cursor::new(bytes))
        .with_guessed_format()
        .ok()
        .and_then(|reader| reader.into_dimensions().ok())
        .is_some_and(|(w, h)| u64::from(w) * u64::from(h) <= MAX_PAGE_PIXELS)
}

/// Whether `device_id` may store `incoming` more bytes.
pub async fn within_quota(pool: &SqlitePool, device_id: &str, incoming: i64) -> Result<bool, String> {
    let (count, bytes): (i64, i64) = sqlx::query_as(
        "SELECT COUNT(*), COALESCE(SUM(size_bytes), 0) FROM documents WHERE device_id = ?",
    )
    .bind(device_id)
    .fetch_one(pool)
    .await
    .map_err(|e| e.to_string())?;
    Ok(count < MAX_DOCUMENTS_PER_DEVICE && bytes + incoming <= MAX_BYTES_PER_DEVICE)
}

type DocumentRow = (
    i64,
    String,
    String,
    String,
    String,
    i64,
    i64,
    Option<String>,
    String,
    String,
);

fn row_to_document(row: DocumentRow) -> ScannedDocument {
    let (
        id,
        title,
        doc_type,
        file_path,
        mime_type,
        page_count,
        size_bytes,
        source_document_ids,
        status,
        created_at,
    ) = row;
    ScannedDocument {
        id,
        title,
        doc_type,
        file_path,
        mime_type,
        page_count,
        size_bytes,
        source_document_ids,
        status,
        created_at,
    }
}

/// Save a single scanned page (JPEG bytes uploaded from the phone) to disk and
/// insert a `documents` row for it.
pub async fn save_scanned_page(
    pool: &SqlitePool,
    data_dir: &Path,
    device_id: &str,
    filename: &str,
    bytes: Vec<u8>,
) -> Result<ScannedDocument, String> {
    let documents_dir = data_dir.join("documents");
    std::fs::create_dir_all(&documents_dir)
        .map_err(|e| format!("Failed to create documents directory: {}", e))?;

    let unique_name = format!("{}.jpg", uuid::Uuid::new_v4());
    let output_path = documents_dir.join(&unique_name);
    std::fs::write(&output_path, &bytes)
        .map_err(|e| format!("Failed to write scanned page: {}", e))?;

    let output_path_str = output_path.to_string_lossy().to_string();
    let size_bytes = bytes.len() as i64;
    let title = if filename.trim().is_empty() {
        unique_name.clone()
    } else {
        clip_title(filename)
    };

    let result = sqlx::query(
        "INSERT INTO documents (device_id, title, doc_type, file_path, mime_type, page_count, size_bytes, status) \
         VALUES (?, ?, 'scan', ?, 'image/jpeg', 1, ?, 'ready')",
    )
    .bind(device_id)
    .bind(&title)
    .bind(&output_path_str)
    .bind(size_bytes)
    .execute(pool)
    .await
    .map_err(|e| e.to_string())?;

    let doc_id = result.last_insert_rowid();

    let row: DocumentRow = sqlx::query_as(
        "SELECT id, title, doc_type, file_path, mime_type, page_count, size_bytes, source_document_ids, status, created_at \
         FROM documents WHERE id = ?",
    )
    .bind(doc_id)
    .fetch_one(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(row_to_document(row))
}

/// List scanned documents.
///
/// `owner` scopes the result to a single device: the HTTP API passes the
/// caller's device id from its bearer token so a paired phone only ever sees
/// its own scans. The desktop UI passes `None` to see every device's, which is
/// the machine owner's prerogative.
pub async fn list_documents(
    pool: &SqlitePool,
    owner: Option<&str>,
) -> Result<Vec<ScannedDocument>, String> {
    let base = "SELECT id, title, doc_type, file_path, mime_type, page_count, size_bytes, source_document_ids, status, created_at \
         FROM documents";

    let rows: Vec<DocumentRow> = match owner {
        Some(device_id) => {
            sqlx::query_as(&format!(
                "{base} WHERE device_id = ? ORDER BY created_at DESC LIMIT 500"
            ))
            .bind(device_id)
            .fetch_all(pool)
            .await
        }
        None => {
            sqlx::query_as(&format!("{base} ORDER BY created_at DESC"))
                .fetch_all(pool)
                .await
        }
    }
    .map_err(|e| e.to_string())?;

    Ok(rows.into_iter().map(row_to_document).collect())
}

/// Delete a document's DB row and its on-disk file. Mirrors
/// `clips::service::delete_clip`'s disk-cleanup pattern, with an added
/// path-containment check (canonicalize + `starts_with` the documents dir)
/// mirroring the check used in `clips::handlers::clips_stream_handler`.
/// `owner`, when set, restricts the delete to a document that device owns —
/// see [`list_documents`]. A mismatched owner is reported as not-found rather
/// than access-denied so the API does not confirm the row exists.
pub async fn delete_document(
    pool: &SqlitePool,
    data_dir: &Path,
    id: i64,
    owner: Option<&str>,
) -> Result<(), String> {
    let row: Option<(String,)> = match owner {
        Some(device_id) => {
            sqlx::query_as("SELECT file_path FROM documents WHERE id = ? AND device_id = ?")
                .bind(id)
                .bind(device_id)
                .fetch_optional(pool)
                .await
        }
        None => sqlx::query_as("SELECT file_path FROM documents WHERE id = ?")
            .bind(id)
            .fetch_optional(pool)
            .await,
    }
    .map_err(|e| e.to_string())?;

    if owner.is_some() && row.is_none() {
        return Err("Document not found".to_string());
    }

    if let Some((file_path,)) = row {
        let path = Path::new(&file_path);
        if path.exists() {
            let documents_dir = data_dir.join("documents");
            let canonical_documents_dir =
                std::fs::canonicalize(&documents_dir).unwrap_or(documents_dir);
            let canonical = std::fs::canonicalize(path)
                .map_err(|e| format!("Failed to resolve document file path: {}", e))?;
            if !canonical.starts_with(&canonical_documents_dir) {
                return Err("Access denied: file outside documents directory".to_string());
            }
            std::fs::remove_file(&canonical)
                .map_err(|e| format!("Failed to delete document file: {}", e))?;
        }
    }

    match owner {
        Some(device_id) => sqlx::query("DELETE FROM documents WHERE id = ? AND device_id = ?")
            .bind(id)
            .bind(device_id)
            .execute(pool)
            .await,
        None => sqlx::query("DELETE FROM documents WHERE id = ?")
            .bind(id)
            .execute(pool)
            .await,
    }
    .map_err(|e| e.to_string())?;
    Ok(())
}

/// Why a merge was refused, so each reason gets its own HTTP status.
#[derive(Debug)]
pub enum MergeError {
    /// The request itself is wrong.
    Invalid(String),
    /// A source page does not exist, or belongs to another device.
    SourceNotFound(i64),
    LimitReached,
    Internal(String),
}

impl std::fmt::Display for MergeError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::Invalid(message) | Self::Internal(message) => f.write_str(message),
            Self::SourceNotFound(id) => write!(f, "Source document {id} not found"),
            Self::LimitReached => f.write_str("Document storage limit reached"),
        }
    }
}

impl From<sqlx::Error> for MergeError {
    fn from(e: sqlx::Error) -> Self {
        Self::Internal(e.to_string())
    }
}

/// Merge multiple existing scanned-page documents into a single multi-page PDF.
/// Inserts a `status = 'processing'` row immediately and returns it, then
/// finishes the actual PDF build in a spawned background task, updating the
/// row to `status = 'completed'` (with final `file_path`/`size_bytes`) or
/// `status = 'failed'` — mirroring `clips::service::create_clip`'s async
/// status-transition pattern.
/// `owner`, when set, requires every source document to belong to that device,
/// so a merge cannot be used to read pages the caller could not list. See
/// [`list_documents`].
pub async fn merge_documents_to_pdf(
    pool: &SqlitePool,
    data_dir: &Path,
    ids: Vec<i64>,
    title: String,
    owner: Option<&str>,
) -> Result<ScannedDocument, MergeError> {
    if ids.is_empty() {
        return Err(MergeError::Invalid(
            "At least one document is required to merge".to_string(),
        ));
    }
    let distinct: std::collections::HashSet<&i64> = ids.iter().collect();
    if ids.len() > MAX_PAGES_PER_MERGE || distinct.len() != ids.len() {
        return Err(MergeError::Invalid(format!(
            "Merge up to {MAX_PAGES_PER_MERGE} different pages at a time"
        )));
    }
    let title = clip_title(&title);
    if let Some(device_id) = owner {
        let (pending,): (i64,) = sqlx::query_as(
            "SELECT COUNT(*) FROM documents WHERE device_id = ? AND status = 'processing'",
        )
        .bind(device_id)
        .fetch_one(pool)
        .await?;
        if pending >= MAX_PENDING_MERGES_PER_DEVICE
            || !within_quota(pool, device_id, 0)
                .await
                .map_err(MergeError::Internal)?
        {
            return Err(MergeError::LimitReached);
        }
    }

    let documents_dir = data_dir.join("documents");
    std::fs::create_dir_all(&documents_dir)
        .map_err(|e| {
        MergeError::Internal(format!("Failed to create documents directory: {}", e))
    })?;

    // Look up each source document's file path (and borrow the first one's
    // device_id for the resulting merged row) in the given order.
    let mut source_paths: Vec<String> = Vec::with_capacity(ids.len());
    let mut device_id: Option<String> = None;
    for id in &ids {
        let row: Option<(String, String)> =
            sqlx::query_as("SELECT file_path, device_id FROM documents WHERE id = ?")
                .bind(id)
                .fetch_optional(pool)
                .await?;
        match row {
            // A source owned by another device is reported as not-found, the
            // same as a nonexistent id, so the merge cannot be used to probe
            // for other devices' document ids.
            Some((_, dev)) if owner.is_some_and(|o| o != dev) => {
                return Err(MergeError::SourceNotFound(*id))
            }
            Some((path, dev)) => {
                if device_id.is_none() {
                    device_id = Some(dev);
                }
                source_paths.push(path);
            }
            None => return Err(MergeError::SourceNotFound(*id)),
        }
    }
    let device_id = device_id
        .or_else(|| owner.map(str::to_string))
        .unwrap_or_else(|| "unknown".to_string());

    let source_document_ids_json = serde_json::to_string(&ids)
        .map_err(|e| MergeError::Internal(e.to_string()))?;
    let page_count = source_paths.len() as i64;
    let output_filename = format!("{}.pdf", uuid::Uuid::new_v4());
    let output_path = documents_dir.join(&output_filename);
    let output_path_str = output_path.to_string_lossy().to_string();

    let result = sqlx::query(
        "INSERT INTO documents (device_id, title, doc_type, file_path, mime_type, page_count, size_bytes, source_document_ids, status) \
         VALUES (?, ?, 'merged_pdf', ?, 'application/pdf', ?, 0, ?, 'processing')",
    )
    .bind(&device_id)
    .bind(&title)
    .bind(&output_path_str)
    .bind(page_count)
    .bind(&source_document_ids_json)
    .execute(pool)
    .await?;

    let doc_id = result.last_insert_rowid();

    let row: (String,) = sqlx::query_as("SELECT created_at FROM documents WHERE id = ?")
        .bind(doc_id)
        .fetch_one(pool)
        .await?;

    // Spawn the actual merge as a background job.
    let pool_clone = pool.clone();
    let output_path_clone = output_path.clone();
    let pdf_title = title.clone();
    tokio::spawn(async move {
        let Ok(_slot) = MERGE_SLOT.acquire().await else {
            return;
        };
        let built_path = output_path_clone.clone();
        let build_result = tokio::task::spawn_blocking(move || {
            build_merged_pdf(&source_paths, &output_path_clone, &pdf_title)
        })
        .await;

        match build_result {
            Ok(Ok(size_bytes)) => {
                let updated = sqlx::query("UPDATE documents SET status = 'completed', size_bytes = ? WHERE id = ?")
                    .bind(size_bytes)
                    .bind(doc_id)
                    .execute(&pool_clone)
                    .await;
                // Deleted while it was being built: nothing refers to the file.
                if updated.is_ok_and(|r| r.rows_affected() == 0) {
                    let _ = std::fs::remove_file(&built_path);
                }
            }
            _ => {
                let _ = std::fs::remove_file(&built_path);
                let _ = sqlx::query("UPDATE documents SET status = 'failed' WHERE id = ?")
                    .bind(doc_id)
                    .execute(&pool_clone)
                    .await;
            }
        }
    });

    Ok(ScannedDocument {
        id: doc_id,
        title,
        doc_type: "merged_pdf".to_string(),
        file_path: output_path_str,
        mime_type: "application/pdf".to_string(),
        page_count,
        size_bytes: 0,
        source_document_ids: Some(source_document_ids_json),
        status: "processing".to_string(),
        created_at: row.0,
    })
}

/// Build a multi-page PDF from a list of source image file paths (in order),
/// one image per page, and write it to `output_path`. Returns the resulting
/// file size in bytes. Runs on a blocking thread pool (invoked via
/// `spawn_blocking`) since image decoding + PDF writing are CPU-bound.
fn open_page(path: &str) -> Result<printpdf::image_crate::DynamicImage, String> {
    let (w, h) = printpdf::image_crate::image_dimensions(path)
        .map_err(|e| format!("Failed to open image {path}: {e}"))?;
    if u64::from(w) * u64::from(h) > MAX_PAGE_PIXELS {
        return Err("Page is too large".to_string());
    }
    printpdf::image_crate::open(path).map_err(|e| format!("Failed to open image {path}: {e}"))
}

fn build_merged_pdf(source_paths: &[String], output_path: &PathBuf, title: &str) -> Result<i64, String> {
    const DPI: f32 = 150.0;

    let mut paths_iter = source_paths.iter();
    let first_path = paths_iter
        .next()
        .ok_or_else(|| "No source pages to merge".to_string())?;

    let first_image = open_page(first_path)?;
    let page_w = Mm(first_image.width() as f32 / DPI * 25.4);
    let page_h = Mm(first_image.height() as f32 / DPI * 25.4);

    let (doc, page1, layer1) = PdfDocument::new(title, page_w, page_h, "Layer 1");
    let layer = doc.get_page(page1).get_layer(layer1);
    let image = Image::from_dynamic_image(&first_image);
    image.add_to_layer(
        layer,
        ImageTransform {
            dpi: Some(DPI),
            ..Default::default()
        },
    );

    for path in paths_iter {
        let img = open_page(path)?;
        let page_w = Mm(img.width() as f32 / DPI * 25.4);
        let page_h = Mm(img.height() as f32 / DPI * 25.4);
        let (page_idx, layer_idx) = doc.add_page(page_w, page_h, "Layer 1");
        let layer = doc.get_page(page_idx).get_layer(layer_idx);
        let image = Image::from_dynamic_image(&img);
        image.add_to_layer(
            layer,
            ImageTransform {
                dpi: Some(DPI),
                ..Default::default()
            },
        );
    }

    let file = std::fs::File::create(output_path)
        .map_err(|e| format!("Failed to create PDF file: {}", e))?;
    let mut writer = std::io::BufWriter::new(file);
    doc.save(&mut writer)
        .map_err(|e| format!("Failed to write PDF: {}", e))?;
    drop(writer);

    let metadata = std::fs::metadata(output_path).map_err(|e| e.to_string())?;
    Ok(metadata.len() as i64)
}
