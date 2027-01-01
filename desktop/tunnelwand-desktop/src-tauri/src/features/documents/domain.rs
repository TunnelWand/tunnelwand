use serde::{Deserialize, Serialize};

#[derive(Debug, Serialize, Clone)]
pub struct ScannedDocument {
    pub id: i64,
    pub title: String,
    pub doc_type: String,
    pub file_path: String,
    pub mime_type: String,
    pub page_count: i64,
    pub size_bytes: i64,
    pub source_document_ids: Option<String>,
    pub status: String,
    pub created_at: String,
}

#[derive(Debug, Deserialize, Clone)]
pub struct MergeRequest {
    pub document_ids: Vec<i64>,
    pub title: String,
}
