/// Extracts &SqlitePool from AppState or returns Err("Database not initialized").
/// Usage: let pool = get_pool!(state);
#[macro_export]
macro_rules! get_pool {
    ($state:expr) => {{
        let _db_guard = $state.database.read().await;
        let _db = _db_guard
            .as_ref()
            .ok_or_else(|| "Database not initialized".to_string())?;
        // We need the pool to outlive the guard, so clone the Arc
        _db.pool.clone()
    }};
}
