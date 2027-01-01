use crate::features::notifications::domain::Notification;
use crate::state::AppState;
use tokio::sync::RwLock;

/// Records something the user should hear about and tells the open window.
pub async fn notify(state: &AppState, icon_type: &str, title: &str, body: String) {
    add_notification(&state.notifications, icon_type.into(), title.into(), body).await;
    state.emit_event("notifications-changed", ());
}

pub async fn list_notifications(store: &RwLock<Vec<Notification>>) -> Vec<Notification> {
    let guard = store.read().await;
    guard.clone()
}

pub async fn add_notification(
    store: &RwLock<Vec<Notification>>,
    icon_type: String,
    title: String,
    body: String,
) {
    let mut guard = store.write().await;
    let notification = Notification {
        id: uuid::Uuid::new_v4().to_string(),
        icon_type,
        title,
        body,
        read: false,
        created_at: chrono::Utc::now().to_rfc3339(),
        read_by: Default::default(),
        hidden_from: Default::default(),
    };
    guard.push(notification);
    if guard.len() > 100 {
        guard.remove(0);
    }
}

pub async fn mark_all_read(store: &RwLock<Vec<Notification>>) {
    let mut guard = store.write().await;
    for n in guard.iter_mut() {
        n.read = true;
    }
}

pub async fn clear_notifications(store: &RwLock<Vec<Notification>>) {
    let mut guard = store.write().await;
    guard.clear();
}

/// The list as one phone sees it.
pub async fn list_for_device(store: &RwLock<Vec<Notification>>, device_id: &str) -> Vec<Notification> {
    store
        .read()
        .await
        .iter()
        .filter(|n| !n.hidden_from.contains(device_id))
        .map(|n| Notification {
            read: n.read || n.read_by.contains(device_id),
            ..n.clone()
        })
        .collect()
}

pub async fn mark_all_read_for(store: &RwLock<Vec<Notification>>, device_id: &str) {
    for n in store.write().await.iter_mut() {
        n.read_by.insert(device_id.to_string());
    }
}

pub async fn hide_all_from(store: &RwLock<Vec<Notification>>, device_id: &str) {
    for n in store.write().await.iter_mut() {
        n.hidden_from.insert(device_id.to_string());
    }
}
