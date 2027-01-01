#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    // Fix white screen on Wayland (WebKit/wry DMABUF issue) — Linux only
    #[cfg(target_os = "linux")]
    std::env::set_var("WEBKIT_DISABLE_DMABUF_RENDERER", "1");

    tunnelwand_lib::run()
}
