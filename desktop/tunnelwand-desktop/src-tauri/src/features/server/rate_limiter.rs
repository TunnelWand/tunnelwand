use std::collections::HashMap;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::RwLock;

/// Simple in-memory rate limiter for pairing attempts
#[derive(Clone)]
pub struct RateLimiter {
    /// IP -> (attempts, last_attempt_time)
    attempts: Arc<RwLock<HashMap<String, (u32, Instant)>>>,
    max_attempts: u32,
    window: Duration,
}

impl RateLimiter {
    pub fn new(max_attempts: u32, window_secs: u64) -> Self {
        Self {
            attempts: Arc::new(RwLock::new(HashMap::new())),
            max_attempts,
            window: Duration::from_secs(window_secs),
        }
    }

    pub async fn check(&self, ip: &str) -> bool {
        let now = Instant::now();
        let mut attempts = self.attempts.write().await;

        // Clean up old entries
        attempts.retain(|_, (_, last_time)| now.duration_since(*last_time) < self.window);

        let entry = attempts.entry(ip.to_string()).or_insert((0, now));

        // Reset if window expired
        if now.duration_since(entry.1) >= self.window {
            *entry = (0, now);
        }

        if entry.0 >= self.max_attempts {
            return false;
        }

        entry.0 += 1;
        entry.1 = now;
        true
    }

    /// Get remaining attempts for an IP
    pub async fn remaining(&self, ip: &str) -> u32 {
        let now = Instant::now();
        let attempts = self.attempts.read().await;

        if let Some((count, last_time)) = attempts.get(ip) {
            if now.duration_since(*last_time) < self.window {
                return self.max_attempts.saturating_sub(*count);
            }
        }
        self.max_attempts
    }
}
