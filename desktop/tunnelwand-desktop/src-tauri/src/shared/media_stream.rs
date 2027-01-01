use std::path::Path;

use axum::{
    body::Body,
    http::{header, response::Builder, HeaderMap, Response, StatusCode},
};
use tokio::io::{AsyncReadExt, AsyncSeekExt};
use tokio_util::io::ReaderStream;

pub async fn stream_file_response(
    path: &Path,
    mime: &str,
    request_headers: &HeaderMap,
    allow_cors: bool,
) -> Response<Body> {
    let metadata = match tokio::fs::metadata(path).await {
        Ok(metadata) => metadata,
        Err(e) => {
            tracing::warn!("Cannot stream {}: {e}", path.display());
            return text_response(StatusCode::NOT_FOUND, "File not found".into(), allow_cors);
        }
    };
    let file_size = metadata.len();

    let range = request_headers
        .get(header::RANGE)
        .and_then(|value| value.to_str().ok())
        .and_then(|value| parse_range(value, file_size));

    let mut file = match tokio::fs::File::open(path).await {
        Ok(file) => file,
        Err(e) => return internal_error(e, allow_cors),
    };

    let (status, start, end) = match range {
        Some((start, end)) => (StatusCode::PARTIAL_CONTENT, start, end),
        None if request_headers.contains_key(header::RANGE) && file_size > 0 => {
            return range_not_satisfiable(file_size, allow_cors);
        }
        None if file_size == 0 => (StatusCode::OK, 0, 0),
        None => (StatusCode::OK, 0, file_size - 1),
    };

    let content_length = if file_size == 0 { 0 } else { end - start + 1 };
    if start > 0 {
        if let Err(e) = file.seek(std::io::SeekFrom::Start(start)).await {
            return internal_error(e, allow_cors);
        }
    }

    let reader = file.take(content_length);
    let stream = ReaderStream::new(reader);

    let mut builder = Response::builder()
        .status(status)
        .header(header::CONTENT_TYPE, mime)
        .header(header::ACCEPT_RANGES, "bytes")
        .header(header::CONTENT_LENGTH, content_length.to_string());

    if status == StatusCode::PARTIAL_CONTENT {
        builder = builder.header(
            header::CONTENT_RANGE,
            format!("bytes {}-{}/{}", start, end, file_size),
        );
    }
    if allow_cors {
        builder = builder.header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*");
    }

    build_response(builder, Body::from_stream(stream), allow_cors)
}

fn parse_range(value: &str, file_size: u64) -> Option<(u64, u64)> {
    if file_size == 0 {
        return None;
    }

    let range = value.strip_prefix("bytes=")?;
    let (start_raw, end_raw) = range.split_once('-')?;

    if start_raw.is_empty() {
        let suffix_len = end_raw.parse::<u64>().ok()?;
        if suffix_len == 0 {
            return None;
        }
        let start = file_size.saturating_sub(suffix_len);
        return Some((start, file_size - 1));
    }

    let start = start_raw.parse::<u64>().ok()?;
    if start >= file_size {
        return None;
    }

    let end = if end_raw.is_empty() {
        file_size - 1
    } else {
        end_raw.parse::<u64>().ok()?.min(file_size - 1)
    };

    if start > end {
        None
    } else {
        Some((start, end))
    }
}

fn range_not_satisfiable(file_size: u64, allow_cors: bool) -> Response<Body> {
    let mut builder = Response::builder()
        .status(StatusCode::RANGE_NOT_SATISFIABLE)
        .header(header::CONTENT_RANGE, format!("bytes */{}", file_size));
    if allow_cors {
        builder = builder.header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*");
    }
    build_response(builder, Body::empty(), allow_cors)
}

fn text_response(status: StatusCode, text: String, allow_cors: bool) -> Response<Body> {
    let mut builder = Response::builder()
        .status(status)
        .header(header::CONTENT_TYPE, "text/plain; charset=utf-8");
    if allow_cors {
        builder = builder.header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*");
    }
    build_response(builder, Body::from(text), allow_cors)
}

fn internal_error(e: std::io::Error, allow_cors: bool) -> Response<Body> {
    tracing::error!("Streaming failed: {e}");
    text_response(StatusCode::INTERNAL_SERVER_ERROR, "Internal error".into(), allow_cors)
}

fn build_response(builder: Builder, body: Body, allow_cors: bool) -> Response<Body> {
    match builder.body(body) {
        Ok(response) => response,
        Err(e) => text_response(StatusCode::INTERNAL_SERVER_ERROR, e.to_string(), allow_cors),
    }
}

#[cfg(test)]
mod error_body_tests {
    use super::*;

    #[tokio::test]
    async fn a_missing_file_is_not_explained_with_the_os_error() {
        let response = stream_file_response(
            Path::new("/nonexistent/film.mp4"),
            "video/mp4",
            &HeaderMap::new(),
            false,
        )
        .await;

        assert_eq!(response.status(), StatusCode::NOT_FOUND);
        let body = axum::body::to_bytes(response.into_body(), 1024).await.unwrap();
        assert_eq!(&body[..], b"File not found");
    }
}
