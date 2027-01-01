//! What one host on the network can hold open at once.

use axum::body::Body;
use axum::response::Response;
use axum_server::accept::Accept;
use std::collections::HashMap;
use std::future::Future;
use std::io;
use std::net::IpAddr;
use std::pin::Pin;
use std::sync::{Arc, Mutex};
use std::task::{Context, Poll};
use std::time::Duration;
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};
use tokio::net::TcpStream;
use tokio::time::{Instant, Sleep};

pub const MAX_CONNECTIONS: usize = 256;
pub const MAX_CONNECTIONS_PER_IP: usize = 32;
/// A connection that moves no bytes either way for this long is dropped. Long
/// enough for a paused video; sockets ping well inside it.
pub const IDLE_TIMEOUT: Duration = Duration::from_secs(600);
pub const MAX_STREAMS: usize = 32;
pub const MAX_STREAMS_PER_DEVICE: usize = 8;

/// Counts how many of something each key holds, up to a limit per key and overall.
#[derive(Clone)]
pub struct Slots<K> {
    held: Arc<Mutex<HashMap<K, usize>>>,
    per_key: usize,
    total: usize,
}

/// One held slot; dropping it frees it.
pub struct Slot<K: std::hash::Hash + Eq> {
    held: Arc<Mutex<HashMap<K, usize>>>,
    key: K,
}

impl<K: std::hash::Hash + Eq + Clone> Slots<K> {
    pub fn new(per_key: usize, total: usize) -> Self {
        Self {
            held: Default::default(),
            per_key,
            total,
        }
    }

    pub fn take(&self, key: K) -> Option<Slot<K>> {
        let mut held = self.held.lock().unwrap_or_else(|e| e.into_inner());
        if held.values().sum::<usize>() >= self.total
            || held.get(&key).copied().unwrap_or(0) >= self.per_key
        {
            return None;
        }
        *held.entry(key.clone()).or_default() += 1;
        Some(Slot {
            held: Arc::clone(&self.held),
            key,
        })
    }
}

impl<K: std::hash::Hash + Eq> Drop for Slot<K> {
    fn drop(&mut self) {
        let mut held = self.held.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(count) = held.get_mut(&self.key) {
            *count -= 1;
            if *count == 0 {
                held.remove(&self.key);
            }
        }
    }
}

/// Keeps `slot` until the response body has been sent or abandoned.
pub fn hold_until_sent<S: Send + 'static>(response: Response, slot: S) -> Response {
    use futures::StreamExt;
    let (parts, body) = response.into_parts();
    let body = body.into_data_stream().map(move |chunk| {
        let _held = &slot;
        chunk
    });
    Response::from_parts(parts, Body::from_stream(body))
}

/// A connection that counts against its address and dies when it goes quiet.
pub struct Guarded<S> {
    inner: S,
    idle: Pin<Box<Sleep>>,
    timeout: Duration,
    _slot: Option<Slot<IpAddr>>,
}

impl<S> Guarded<S> {
    pub fn new(inner: S, timeout: Duration, slot: Option<Slot<IpAddr>>) -> Self {
        Self {
            inner,
            idle: Box::pin(tokio::time::sleep(timeout)),
            timeout,
            _slot: slot,
        }
    }

    /// Progress restarts the clock; no progress for too long is an error.
    fn watch<T>(
        &mut self,
        cx: &mut Context<'_>,
        result: Poll<io::Result<T>>,
    ) -> Poll<io::Result<T>> {
        if result.is_ready() {
            let deadline = Instant::now() + self.timeout;
            self.idle.as_mut().reset(deadline);
            result
        } else if self.idle.as_mut().poll(cx).is_ready() {
            Poll::Ready(Err(io::ErrorKind::TimedOut.into()))
        } else {
            Poll::Pending
        }
    }
}

impl<S: AsyncRead + Unpin> AsyncRead for Guarded<S> {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        let result = Pin::new(&mut self.inner).poll_read(cx, buf);
        self.watch(cx, result)
    }
}

impl<S: AsyncWrite + Unpin> AsyncWrite for Guarded<S> {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        let result = Pin::new(&mut self.inner).poll_write(cx, buf);
        self.watch(cx, result)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_shutdown(cx)
    }
}

/// Refuses connections past the limits before any TLS work is done for them.
#[derive(Clone)]
pub struct LimitAcceptor(Slots<IpAddr>);

impl Default for LimitAcceptor {
    fn default() -> Self {
        Self(Slots::new(MAX_CONNECTIONS_PER_IP, MAX_CONNECTIONS))
    }
}

impl<S: Send + 'static> Accept<TcpStream, S> for LimitAcceptor {
    type Stream = Guarded<TcpStream>;
    type Service = S;
    type Future = std::future::Ready<io::Result<(Self::Stream, S)>>;

    fn accept(&self, stream: TcpStream, service: S) -> Self::Future {
        std::future::ready(
            stream
                .peer_addr()
                .and_then(|peer| {
                    self.0
                        .take(peer.ip())
                        .ok_or_else(|| io::ErrorKind::ConnectionRefused.into())
                })
                .map(|slot| (Guarded::new(stream, IDLE_TIMEOUT, Some(slot)), service)),
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn one_key_cannot_take_every_slot() {
        let slots = Slots::new(2, 3);
        let first = slots.take("a");
        let _second = slots.take("a");
        assert!(slots.take("a").is_none());
        let _third = slots.take("b").unwrap();
        assert!(slots.take("c").is_none());
        drop(first);
        assert!(slots.take("c").is_some());
    }

    #[tokio::test(start_paused = true)]
    async fn a_silent_connection_is_dropped() {
        use tokio::io::AsyncReadExt;
        let (ours, _theirs) = tokio::io::duplex(8);
        let mut guarded = Guarded::new(ours, IDLE_TIMEOUT, None);
        let error = guarded.read(&mut [0; 8]).await.unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::TimedOut);
    }
}
