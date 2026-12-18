//! Lõi logic zFamily. Không đụng mạng, đĩa, đồng hồ hay số ngẫu nhiên: mọi thứ đó do Kotlin đưa vào
//! (thời gian `now_ms`, `client_id`, byte nhận được). Nhờ vậy mọi hàm chạy được trong `cargo test`
//! mà không cần Android, và kết quả lặp lại được.
//!
//! Hợp đồng với server nằm ở `Docs/API.md`.

pub mod backoff;
pub mod chatlist;
pub mod outbox;
pub mod quality;
pub mod split;
pub mod sse;
pub mod sync;
pub mod timeline;
pub mod types;
pub mod upload;

pub use types::*;
