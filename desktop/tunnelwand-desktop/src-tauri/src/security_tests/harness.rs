use crate::shared::database::Database;
use crate::state::AppState;
use std::sync::Arc;

/// The real router on a loopback socket, with a throwaway database and library.
pub struct TestServer {
    pub state: Arc<AppState>,
    pub base: String,
    pub addr: std::net::SocketAddr,
    pub client: reqwest::Client,
    pub dir: tempfile::TempDir,
    pub _shutdown: tokio::sync::oneshot::Sender<()>,
}

pub struct Phone {
    pub device_id: String,
    pub token: String,
    pub refresh_token: String,
}

impl TestServer {
    pub async fn start() -> Self {
        let dir = tempfile::tempdir().unwrap();
        std::fs::create_dir_all(dir.path().join("library")).unwrap();
        std::fs::create_dir_all(dir.path().join("data")).unwrap();
        let state = Arc::new(AppState::new());
        let db = Database::new(&dir.path().join("data").join("test.db"))
            .await
            .unwrap();
        *state.database.write().await = Some(db);
        *state.data_dir.write().await = Some(dir.path().join("data"));
        state.settings.write().await.video_folders =
            vec![dir.path().join("library").to_string_lossy().into_owned()];

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let (shutdown, shutdown_rx) = tokio::sync::oneshot::channel();
        tokio::spawn(crate::features::server::router::serve_http_server(
            Arc::clone(&state),
            Vec::new(),
            listener,
            shutdown_rx,
        ));

        Self {
            state,
            base: format!("http://{addr}"),
            addr,
            client: reqwest::Client::new(),
            dir,
            _shutdown: shutdown,
        }
    }

    pub fn library(&self) -> std::path::PathBuf {
        self.dir.path().join("library")
    }

    pub async fn pool(&self) -> sqlx::SqlitePool {
        self.state.database.read().await.as_ref().unwrap().pool.clone()
    }

    /// `POST /api/v1/auth/pair` with a freshly shown code.
    pub async fn try_pair(&self, body: serde_json::Value) -> reqwest::Response {
        let mut body = body;
        body["pairing_code"] = self.state.pairing_codes.generate().await.into();
        self.client
            .post(format!("{}/api/v1/auth/pair", self.base))
            .json(&body)
            .send()
            .await
            .unwrap()
    }

    pub async fn pair(&self, device_id: &str, secret: &str) -> Phone {
        let response = self
            .try_pair(serde_json::json!({
                "device_id": device_id,
                "device_secret": secret,
                "device_name": device_id,
            }))
            .await;
        assert_eq!(response.status(), 200);
        let body: serde_json::Value = response.json().await.unwrap();
        let text = |key: &str| body[key].as_str().unwrap().to_string();
        Phone {
            device_id: text("device_id"),
            token: text("token"),
            refresh_token: text("refresh_token"),
        }
    }

    pub async fn status_of_get(&self, path: &str, token: &str) -> u16 {
        self.client
            .get(format!("{}{path}", self.base))
            .bearer_auth(token)
            .send()
            .await
            .unwrap()
            .status()
            .as_u16()
    }

    pub async fn refresh_status(&self, refresh_token: &str) -> u16 {
        self.client
            .post(format!("{}/api/v1/auth/refresh", self.base))
            .json(&serde_json::json!({ "refresh_token": refresh_token }))
            .send()
            .await
            .unwrap()
            .status()
            .as_u16()
    }
}
