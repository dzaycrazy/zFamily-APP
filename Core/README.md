# Core — lõi Rust của app Android

- `zf-core/` — logic thuần (không I/O, không phụ thuộc): parser SSE, outbox, tách tin, kế hoạch upload, đồng bộ danh sách/tin. `cd Core && cargo test --offline` chạy được không cần mạng.
- `uniffi/` — cầu sang Kotlin (UniFFI 0.28). Cần mạng để build.
- `build-android.sh` — build `.so` cho 3 ABI + sinh binding Kotlin vào `../Native-App`.
- `zf-core/tests/fixtures/split.tsv` — dữ liệu đối chiếu với `splitText` của server. File này do repo server sinh (`node tools/gen-android-fixtures.js`) rồi nằm sẵn ở đây; app không cần server để chạy test.

Hợp đồng với server: `../Docs/API.md`.
