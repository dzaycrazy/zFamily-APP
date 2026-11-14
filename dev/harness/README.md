# Test logic thuần (không cần Slint / ureq / image)

Chạy được ở bất cứ đâu có Rust, không cần mạng:

    ZF_TEST_DIR=/tmp/zf-test cargo test      # (trong thư mục dev/harness)

Kiểm tra `src/blob.rs` (tải xuống đĩa, giới hạn, huỷ, dọn tệp tạm), `src/imgerr.rs` (nhận diện định dạng, lý do lỗi),
`src/apierr.rs`, `src/fmt.rs`. KHÔNG kiểm tra `imgload.rs` / `app.rs` / `app.slint` (cần cả Slint + image).
