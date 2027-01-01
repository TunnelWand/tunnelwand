//! The browser half of signing in to a TunnelWand account with Google: the
//! system browser, PKCE and a loopback redirect (RFC 8252).
//!
//! This only obtains an authorization code. The account server redeems it, with
//! the client secret that never reaches this app, and checks the ID token. The
//! nonce comes from that server and the frontend sends it back with the code.

use std::sync::Mutex;
use std::time::Duration;

use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use rand::{rngs::OsRng, RngCore};
use reqwest::Url;
use serde::Serialize;
use sha2::{Digest, Sha256};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{mpsc, oneshot};

const AUTHORIZATION_ENDPOINT: &str = "https://accounts.google.com/o/oauth2/v2/auth";
/// Shorter than the life of the server's nonce.
const TIMEOUT: Duration = Duration::from_secs(5 * 60);
const REQUEST_TIMEOUT: Duration = Duration::from_secs(10);
const MAX_REQUEST_BYTES: usize = 16 * 1024;

pub const CANCELLED: &str = "Google sign-in was cancelled.";

/// What the account server needs to redeem the sign-in.
#[derive(Debug, Serialize)]
pub struct Authorization {
    pub code: String,
    pub code_verifier: String,
    pub redirect_uri: String,
}

/// The sign-in that is waiting for the browser, so that it can be cancelled.
#[derive(Default)]
pub struct PendingSignIn(Mutex<Option<oneshot::Sender<()>>>);

impl PendingSignIn {
    /// Starts a new attempt, ending any earlier one.
    pub fn begin(&self) -> oneshot::Receiver<()> {
        let (cancel, cancelled) = oneshot::channel();
        // Replacing the sender drops it, which cancels its attempt.
        *self.0.lock().unwrap_or_else(|e| e.into_inner()) = Some(cancel);
        cancelled
    }

    pub fn cancel(&self) {
        self.0.lock().unwrap_or_else(|e| e.into_inner()).take();
    }
}

/// Opens Google's consent screen with `open_browser` and waits for it to
/// redirect back to a port of this machine. `cancelled` ends the wait.
pub async fn authorize(
    client_id: &str,
    nonce: &str,
    open_browser: impl FnOnce(&str) -> Result<(), String>,
    cancelled: oneshot::Receiver<()>,
) -> Result<Authorization, String> {
    authorize_within(TIMEOUT, client_id, nonce, open_browser, cancelled).await
}

async fn authorize_within(
    timeout: Duration,
    client_id: &str,
    nonce: &str,
    open_browser: impl FnOnce(&str) -> Result<(), String>,
    cancelled: oneshot::Receiver<()>,
) -> Result<Authorization, String> {
    if client_id.is_empty() || nonce.is_empty() {
        return Err("The account server did not start a Google sign-in.".into());
    }
    let listener = TcpListener::bind("127.0.0.1:0")
        .await
        .map_err(|e| format!("Could not listen for Google's answer: {e}"))?;
    let port = listener.local_addr().map_err(|e| e.to_string())?.port();
    let redirect_uri = format!("http://127.0.0.1:{port}/callback");
    let state = random_token();
    let code_verifier = random_token();

    let url = authorization_url(client_id, &redirect_uri, &state, nonce, &code_verifier)?;
    open_browser(url.as_str())?;

    let (answer, mut answers) = mpsc::channel(1);
    let wait = async {
        loop {
            tokio::select! {
                accepted = listener.accept() => {
                    let (stream, _) = accepted.map_err(|e| e.to_string())?;
                    // Browsers open spare connections; none may hold up another.
                    tokio::spawn(handle(stream, state.clone(), answer.clone()));
                }
                Some(result) = answers.recv() => return result,
            }
        }
    };
    let code: String = tokio::select! {
        result = tokio::time::timeout(timeout, wait) => {
            result.map_err(|_| "Google sign-in timed out. Please try again.".to_string())??
        }
        _ = cancelled => return Err(CANCELLED.into()),
    };

    Ok(Authorization {
        code,
        code_verifier,
        redirect_uri,
    })
}

/// 256 random bits, URL-safe: 43 characters, as PKCE wants at least.
fn random_token() -> String {
    let mut bytes = [0u8; 32];
    OsRng.fill_bytes(&mut bytes);
    URL_SAFE_NO_PAD.encode(bytes)
}

fn code_challenge(verifier: &str) -> String {
    URL_SAFE_NO_PAD.encode(Sha256::digest(verifier.as_bytes()))
}

fn authorization_url(
    client_id: &str,
    redirect_uri: &str,
    state: &str,
    nonce: &str,
    code_verifier: &str,
) -> Result<Url, String> {
    Url::parse_with_params(
        AUTHORIZATION_ENDPOINT,
        [
            ("client_id", client_id),
            ("redirect_uri", redirect_uri),
            ("response_type", "code"),
            ("scope", "openid email"),
            ("code_challenge", code_challenge(code_verifier).as_str()),
            ("code_challenge_method", "S256"),
            ("state", state),
            ("nonce", nonce),
            // So that the person chooses, even if the browser is signed in.
            ("prompt", "select_account"),
        ],
    )
    .map_err(|e| e.to_string())
}

#[derive(Debug, PartialEq)]
enum Callback {
    Code(String),
    Refused(String),
    /// Not the answer to this sign-in: keep waiting.
    Unrelated,
}

/// Reads the answer out of an HTTP request. Only a request that carries this
/// sign-in's `state` counts, so that another program or web page cannot end the
/// attempt or slip in a code of its own.
fn parse_callback(request: &str, state: &str) -> Callback {
    let mut line = request.lines().next().unwrap_or_default().split(' ');
    let (Some("GET"), Some(target)) = (line.next(), line.next()) else {
        return Callback::Unrelated;
    };
    let Ok(url) = Url::parse(&format!("http://127.0.0.1{target}")) else {
        return Callback::Unrelated;
    };
    let param = |name: &str| {
        url.query_pairs()
            .find(|(key, _)| key == name)
            .map(|(_, value)| value.into_owned())
    };
    if url.path() != "/callback" || param("state").as_deref() != Some(state) {
        return Callback::Unrelated;
    }
    match (param("error"), param("code")) {
        (Some(error), _) if error == "access_denied" => Callback::Refused(CANCELLED.into()),
        (Some(error), _) => Callback::Refused(format!("Google refused the sign-in ({error}).")),
        (None, Some(code)) if !code.is_empty() => Callback::Code(code),
        _ => Callback::Unrelated,
    }
}

async fn handle(
    mut stream: TcpStream,
    state: String,
    answer: mpsc::Sender<Result<String, String>>,
) {
    let Ok(Some(request)) = tokio::time::timeout(REQUEST_TIMEOUT, read_head(&mut stream)).await
    else {
        return;
    };
    let callback = parse_callback(&request, &state);
    let (status, message) = match &callback {
        Callback::Code(_) => ("200 OK", "You can close this tab and return to TunnelWand."),
        Callback::Refused(_) => (
            "200 OK",
            "Sign-in was not completed. Return to TunnelWand to try again.",
        ),
        Callback::Unrelated => ("404 Not Found", "Nothing here."),
    };
    // Answered before the result is passed on, which closes the listener.
    respond(&mut stream, status, message).await;
    let result = match callback {
        Callback::Code(code) => Ok(code),
        Callback::Refused(reason) => Err(reason),
        Callback::Unrelated => return,
    };
    // Full or closed means an answer was already taken.
    let _ = answer.try_send(result);
}

/// Reads up to the end of the request headers.
async fn read_head(stream: &mut TcpStream) -> Option<String> {
    let mut head = Vec::new();
    let mut buffer = [0u8; 2048];
    while !head.windows(4).any(|w| w == b"\r\n\r\n") {
        let read = stream.read(&mut buffer).await.ok()?;
        if read == 0 || head.len() + read > MAX_REQUEST_BYTES {
            return None;
        }
        head.extend_from_slice(&buffer[..read]);
    }
    Some(String::from_utf8_lossy(&head).into_owned())
}

async fn respond(stream: &mut TcpStream, status: &str, message: &str) {
    let body = format!(
        "<!doctype html><meta charset=\"utf-8\"><title>TunnelWand</title>\
         <body style=\"font-family:sans-serif;text-align:center;padding:60px\"><p>{message}</p>"
    );
    let response = format!(
        "HTTP/1.1 {status}\r\n\
         Content-Type: text/html; charset=utf-8\r\n\
         Content-Length: {}\r\n\
         Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'\r\n\
         Referrer-Policy: no-referrer\r\n\
         Cache-Control: no-store\r\n\
         Connection: close\r\n\r\n{body}",
        body.len()
    );
    let _ = stream.write_all(response.as_bytes()).await;
    let _ = stream.shutdown().await;
}

#[cfg(test)]
mod tests {
    use super::*;

    fn query(url: &str, name: &str) -> String {
        Url::parse(url)
            .unwrap()
            .query_pairs()
            .find(|(key, _)| key == name)
            .map(|(_, value)| value.into_owned())
            .unwrap_or_else(|| panic!("no {name} in {url}"))
    }

    /// Sends `request` to the port in `redirect_uri` and returns the response.
    async fn send(redirect_uri: &str, target: &str) -> String {
        let port = Url::parse(redirect_uri).unwrap().port().unwrap();
        let mut stream = TcpStream::connect(("127.0.0.1", port)).await.unwrap();
        let request = format!("GET {target} HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\n\r\n");
        stream.write_all(request.as_bytes()).await.unwrap();
        let mut response = String::new();
        stream.read_to_string(&mut response).await.unwrap();
        response
    }

    /// Runs a sign-in whose "browser" is `visit`, given the consent screen URL.
    async fn run<F, Fut>(visit: F) -> (Result<Authorization, String>, String)
    where
        F: FnOnce(String) -> Fut + Send + 'static,
        Fut: std::future::Future<Output = ()> + Send + 'static,
    {
        let pending = PendingSignIn::default();
        let (seen, opened) = oneshot::channel();
        let result = authorize_within(
            Duration::from_secs(5),
            "client-1",
            "nonce-1",
            |url| {
                let url = url.to_string();
                seen.send(url.clone()).unwrap();
                tokio::spawn(visit(url));
                Ok(())
            },
            pending.begin(),
        )
        .await;
        (result, opened.await.unwrap())
    }

    #[test]
    fn challenge_is_the_rfc_7636_one() {
        // The example of RFC 7636, appendix B.
        assert_eq!(
            code_challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        );
        assert_eq!(random_token().len(), 43);
        assert_ne!(random_token(), random_token());
    }

    #[tokio::test]
    async fn returns_the_code_with_its_verifier_and_nothing_secret_in_the_url() {
        let (result, url) = run(|url| async move {
            let redirect = query(&url, "redirect_uri");
            let state = query(&url, "state");
            let target = format!("/callback?state={state}&code=4%2Fabc&scope=openid");
            let response = send(&redirect, &target).await;
            assert!(response.starts_with("HTTP/1.1 200"), "{response}");
            assert!(response.contains("default-src 'none'"));
        })
        .await;
        let authorization = result.unwrap();

        assert!(url.starts_with(AUTHORIZATION_ENDPOINT));
        assert_eq!(authorization.code, "4/abc");
        assert_eq!(authorization.redirect_uri, query(&url, "redirect_uri"));
        assert!(authorization.redirect_uri.starts_with("http://127.0.0.1:"));
        assert_eq!(query(&url, "client_id"), "client-1");
        assert_eq!(query(&url, "nonce"), "nonce-1");
        assert_eq!(query(&url, "response_type"), "code");
        assert_eq!(query(&url, "scope"), "openid email");
        assert_eq!(query(&url, "code_challenge_method"), "S256");
        assert_eq!(
            query(&url, "code_challenge"),
            code_challenge(&authorization.code_verifier)
        );
        assert!(!url.contains(&authorization.code_verifier));
    }

    #[tokio::test]
    async fn ignores_requests_that_are_not_the_answer() {
        let (result, _) = run(|url| async move {
            let redirect = query(&url, "redirect_uri");
            let state = query(&url, "state");
            // A spare connection that never says anything.
            let port = Url::parse(&redirect).unwrap().port().unwrap();
            let _idle = TcpStream::connect(("127.0.0.1", port)).await.unwrap();
            for target in [
                "/favicon.ico".to_string(),
                "/callback?code=injected".to_string(),
                "/callback?state=wrong&code=injected".to_string(),
                "/callback?state=wrong&error=access_denied".to_string(),
                format!("/other?state={state}&code=injected"),
                format!("/callback?state={state}"),
            ] {
                let response = send(&redirect, &target).await;
                assert!(response.starts_with("HTTP/1.1 404"), "{target}: {response}");
            }
            send(&redirect, &format!("/callback?state={state}&code=real")).await;
        })
        .await;
        assert_eq!(result.unwrap().code, "real");
    }

    #[tokio::test]
    async fn reports_a_refusal() {
        let (result, _) = run(|url| async move {
            let state = query(&url, "state");
            send(
                &query(&url, "redirect_uri"),
                &format!("/callback?state={state}&error=access_denied"),
            )
            .await;
        })
        .await;
        assert_eq!(result.unwrap_err(), CANCELLED);
    }

    #[tokio::test]
    async fn stops_when_cancelled_or_replaced() {
        let pending = PendingSignIn::default();
        let first = authorize("client-1", "nonce-1", |_| Ok(()), pending.begin());
        let second_cancelled = pending.begin();
        assert_eq!(first.await.unwrap_err(), CANCELLED);

        let second = authorize("client-1", "nonce-1", |_| Ok(()), second_cancelled);
        pending.cancel();
        assert_eq!(second.await.unwrap_err(), CANCELLED);
    }

    #[tokio::test]
    async fn times_out_and_reports_a_browser_that_would_not_open() {
        let pending = PendingSignIn::default();
        let error = authorize_within(
            Duration::from_millis(50),
            "client-1",
            "nonce-1",
            |_| Ok(()),
            pending.begin(),
        )
        .await
        .unwrap_err();
        assert!(error.contains("timed out"), "{error}");

        let error = authorize(
            "client-1",
            "nonce-1",
            |_| Err("no browser".into()),
            pending.begin(),
        )
        .await
        .unwrap_err();
        assert_eq!(error, "no browser");

        let error = authorize("", "nonce-1", |_| panic!("opened"), pending.begin())
            .await
            .unwrap_err();
        assert!(error.contains("did not start"), "{error}");
    }
}
