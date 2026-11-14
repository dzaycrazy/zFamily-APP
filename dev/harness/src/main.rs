#![allow(dead_code)]
#[path = "../../../src/fmt.rs"]
mod fmt;
#[path = "../../../src/apierr.rs"]
mod apierr;
mod store {
    pub fn data_dir() -> Option<std::path::PathBuf> {
        Some(std::path::PathBuf::from(std::env::var("ZF_TEST_DIR").unwrap()))
    }
}
#[path = "../../../src/blob.rs"]
mod blob;
#[path = "../../../src/imgerr.rs"]
mod imgerr;

#[path = "../../../src/downloads.rs"]
mod downloads;
#[path = "../../../src/chunkup.rs"]
mod chunkup;
#[path = "../../../src/dlpolicy.rs"]
mod dlpolicy; // v44: luật tải theo cài đặt (chỉ Wi-Fi · trần dung lượng) — test nằm trong file
#[path = "../../../src/quote.rs"]
mod quote; // v44: chữ khung trích dẫn trả lời Story / Ghi chú — test nằm trong file
#[path = "../../../src/md.rs"]
mod md; // v44: bộ phân tích markdown kiểu Discord — test nằm trong file
#[path = "../../../src/privacy.rs"]
mod privacy; // v45: luật bật/tắt/xoay vòng + chữ của bảng Riêng tư — test nằm trong file

fn main() {}

#[cfg(test)]
mod tests {
    use super::apierr::ApiErr;
    use super::blob::*;
    use super::imgerr::*;
    use std::io::{Read, Seek, SeekFrom};
    use std::sync::Mutex;

    // các test dùng chung 1 thư mục tạm → chạy tuần tự
    static LOCK: Mutex<()> = Mutex::new(());

    /// Nguồn dữ liệu giả: `n` byte theo mẫu (i % 251), có thể lỗi giữa chừng
    struct Gen { i: u64, n: u64, fail_at: Option<u64> }
    impl Read for Gen {
        fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
            if let Some(f) = self.fail_at { if self.i >= f { return Err(std::io::Error::new(std::io::ErrorKind::TimedOut, "timeout")); } }
            if self.i >= self.n { return Ok(0); }
            let k = (buf.len() as u64).min(self.n - self.i) as usize;
            for j in 0..k { buf[j] = ((self.i + j as u64) % 251) as u8; }
            self.i += k as u64;
            Ok(k)
        }
    }
    fn gen(n: u64) -> Gen { Gen { i: 0, n, fail_at: None } }
    fn leftovers() -> usize {
        let d = std::path::PathBuf::from(std::env::var("ZF_TEST_DIR").unwrap()).join("dl");
        std::fs::read_dir(d).map(|r| r.flatten().count()).unwrap_or(0)
    }
    const MB: u64 = 1024 * 1024;

    #[test]
    fn small_in_memory() {
        let _g = LOCK.lock().unwrap();
        let mut calls = 0;
        let b = drain(gen(1000), Some(1000), 1 << 30, &mut |_, _| { calls += 1; true }).unwrap();
        assert!(matches!(b, Blob::Mem(_)));
        assert_eq!(b.len(), 1000);
        assert_eq!(b.head().len(), 64);
        assert_eq!(b.head()[5], 5);
        assert!(calls >= 2);
    }

    #[test]
    fn spills_to_disk_and_cleans_up() {
        let _g = LOCK.lock().unwrap();
        let before = leftovers();
        let b = drain(gen(40 * MB), Some(40 * MB), 1 << 30, &mut |_, _| true).unwrap();
        assert!(matches!(b, Blob::Disk(..)));
        assert_eq!(b.len(), 40 * MB);
        assert_eq!(leftovers(), before + 1);
        // nội dung đúng + seek được
        let mut r = b.open().unwrap();
        r.seek(SeekFrom::Start(30 * MB + 7)).unwrap();
        let mut x = [0u8; 4];
        r.read_exact(&mut x).unwrap();
        for k in 0..4 { assert_eq!(x[k], (((30 * MB + 7) + k as u64) % 251) as u8); }
        // mở lần 2 vẫn từ đầu
        let mut r2 = b.open().unwrap();
        let mut y = [0u8; 3];
        r2.read_exact(&mut y).unwrap();
        assert_eq!(y, [0, 1, 2]);
        drop(r); drop(r2);
        drop(b);
        assert_eq!(leftovers(), before, "Drop phải xoá tệp tạm");
    }

    #[test]
    fn too_big_mid_stream_removes_temp() {
        let _g = LOCK.lock().unwrap();
        let before = leftovers();
        let e = drain(gen(30 * MB), None, 20 * MB, &mut |_, _| true).err().unwrap();
        assert!(matches!(e, ApiErr::TooBig(n) if n > 20 * MB));
        assert_eq!(leftovers(), before);
    }

    #[test]
    fn declared_mismatch_is_net_error() {
        let _g = LOCK.lock().unwrap();
        let e = drain(gen(50), Some(100), 1 << 30, &mut |_, _| true).err().unwrap();
        assert!(matches!(e, ApiErr::Net(_)));
    }

    #[test]
    fn cancel_after_spill_removes_temp() {
        let _g = LOCK.lock().unwrap();
        let before = leftovers();
        let e = drain(gen(100 * MB), Some(100 * MB), 1 << 30, &mut |got, _| got < 20 * MB).err().unwrap();
        assert!(matches!(e, ApiErr::Cancelled));
        assert_eq!(leftovers(), before);
    }

    #[test]
    fn cancel_immediately() {
        let _g = LOCK.lock().unwrap();
        let e = drain(gen(10), Some(10), 1 << 30, &mut |_, _| false).err().unwrap();
        assert!(matches!(e, ApiErr::Cancelled));
    }

    #[test]
    fn read_error_after_spill_removes_temp() {
        let _g = LOCK.lock().unwrap();
        let before = leftovers();
        let r = Gen { i: 0, n: 100 * MB, fail_at: Some(20 * MB) };
        let e = drain(r, None, 1 << 30, &mut |_, _| true).err().unwrap();
        assert!(matches!(e, ApiErr::Net(_)));
        assert_eq!(leftovers(), before);
    }

    #[test]
    fn progress_is_monotonic_and_reaches_total() {
        let _g = LOCK.lock().unwrap();
        let mut last = 0u64;
        let mut seen_total = None;
        let b = drain(gen(3 * MB), Some(3 * MB), 1 << 30, &mut |got, t| { assert!(got >= last); last = got; seen_total = t; true }).unwrap();
        assert_eq!(last, 3 * MB);
        assert_eq!(seen_total, Some(3 * MB));
        assert_eq!(b.len(), 3 * MB);
    }

    #[test]
    fn purge_removes_stale_files() {
        let _g = LOCK.lock().unwrap();
        let p = tmp_file().unwrap();
        std::fs::write(&p, b"x").unwrap();
        assert!(p.exists());
        purge_tmp();
        assert!(!p.exists());
    }

    #[test]
    fn fmt_bytes() {
        assert_eq!(super::fmt::bytes(999), "999 B");
        assert_eq!(super::fmt::bytes(1536), "1,5 KB");
        assert_eq!(super::fmt::bytes(1024 * 1024 * 1024), "1,0 GB");
        assert_eq!(super::fmt::bytes(1_500_000_000), "1,4 GB");
        assert_eq!(super::fmt::bytes(10 * 1024 * 1024 * 1024), "10,0 GB");
    }

    #[test]
    fn sniff_kinds() {
        let n = |h: &[u8]| match sniff(h) { None => "none".to_string(), Some(Kind::Html) => "html".into(), Some(Kind::Other(s)) => s.to_string() };
        assert_eq!(n(b"<!DOCTYPE html><html>"), "html");
        assert_eq!(n(b"  \n<html lang=en>"), "html");
        assert_eq!(n(b"\0\0\0\x18ftypheic\0\0\0\0"), "HEIC/HEIF");
        assert_eq!(n(b"\0\0\0\x20ftypavif\0\0\0\0"), "AVIF");
        assert_eq!(n(b"<svg xmlns=..."), "SVG");
        assert_eq!(n(b"II*\0\x08\0\0\0"), "TIFF");
        assert_eq!(n(b"%PDF-1.7"), "PDF");
        assert_eq!(n(&[b'B', b'M', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]), "BMP");
        assert_eq!(n(b"BM"), "none");
        assert_eq!(n(&[0x89, b'P', b'N', b'G', 13, 10, 26, 10, 0, 0, 0, 0]), "none");
        assert_eq!(n(&[0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10, b'J', b'F', b'I', b'F', 0, 1]), "none");
        assert_eq!(n(b""), "none");
    }

    #[test]
    fn reasons_are_specific() {
        let r = ImgErr::TooManyPixels(12000, 9000).reason();
        assert!(r.contains("12000×9000") && r.contains("108 MP") && r.contains("80 MP"), "{r}");
        let r = ImgErr::TooBig(3 * 1024 * 1024 * 1024).reason();
        assert!(r.contains("3,0 GB") && r.contains("1,0 GB"), "{r}");
        assert!(ImgErr::Unsupported("HEIC/HEIF".into()).reason().contains("HEIC/HEIF"));
        assert!(!ImgErr::Unsupported(String::new()).reason().contains("  "));
        for e in [ImgErr::NotImage, ImgErr::Corrupt, ImgErr::NoMemory, ImgErr::Gone, ImgErr::Forbidden, ImgErr::Net, ImgErr::Disk, ImgErr::Server(500), ImgErr::Auth] {
            assert!(!e.reason().is_empty(), "{:?}", e);
        }
        assert!(ImgErr::Cancelled.reason().is_empty());
    }

    #[test]
    fn tile_note_rules() {
        assert_eq!(ImgErr::TooBig(1).tile_note(), "");          // ảnh nặng: chỉ "chạm để xem"
        assert_eq!(ImgErr::Cancelled.tile_note(), "");
        assert!(!ImgErr::Corrupt.tile_note().is_empty());
        assert!(!ImgErr::TooManyPixels(1, 1).tile_note().is_empty());
    }

    #[test]
    fn api_error_mapping() {
        assert!(matches!(ImgErr::from(ApiErr::Server(404, "x".into())), ImgErr::Gone));
        assert!(matches!(ImgErr::from(ApiErr::Server(410, "x".into())), ImgErr::Gone));
        assert!(matches!(ImgErr::from(ApiErr::Server(403, "x".into())), ImgErr::Forbidden));
        assert!(matches!(ImgErr::from(ApiErr::Server(502, "x".into())), ImgErr::Server(502)));
        assert!(matches!(ImgErr::from(ApiErr::Net("x".into())), ImgErr::Net));
        assert!(matches!(ImgErr::from(ApiErr::Unauthorized), ImgErr::Auth));
        assert!(matches!(ImgErr::from(ApiErr::TooBig(5)), ImgErr::TooBig(5)));
        assert!(matches!(ImgErr::from(ApiErr::Disk("x".into())), ImgErr::Disk));
        assert!(matches!(ImgErr::from(ApiErr::Cancelled), ImgErr::Cancelled));
        assert_eq!(ApiErr::TooBig(2048).text(), "Tệp quá lớn (2,0 KB)");
    }
}


#[cfg(test)]
mod dl_tests {
    use super::chunkup;
    use super::downloads::{self, Kind};
    use std::path::PathBuf;
    use std::sync::Mutex;

    static LOCK: Mutex<()> = Mutex::new(());

    fn fresh(tag: &str) -> PathBuf {
        let d = PathBuf::from(std::env::var("ZF_TEST_DIR").unwrap()).join(format!("dlroot-{}", tag));
        let _ = std::fs::remove_dir_all(&d);
        downloads::init(d.clone()).unwrap();
        d
    }
    fn part_with(k: &str, id: &str, data: &[u8]) -> PathBuf {
        let p = downloads::part_path(k, id).unwrap();
        std::fs::write(&p, data).unwrap();
        p
    }

    #[test]
    fn folders_created() {
        let _g = LOCK.lock().unwrap();
        let d = fresh("folders");
        for x in ["images", "videos", "files", ".tmp"] {
            assert!(d.join(x).is_dir(), "{}", x);
        }
    }

    #[test]
    fn voice_is_never_downloadable() {
        let _g = LOCK.lock().unwrap();
        fresh("voice");
        assert_eq!(downloads::source_path("voice", "abc123").unwrap_err(), downloads::VOICE_MSG);
        assert!(downloads::check_source("/api/chat/voice/abc123").is_err());
        assert!(downloads::check_source("/api/chat/voice/abc123?x=1").is_err());
        assert!(downloads::check_source("/api/chat/file/abc123").is_ok());
        assert!(downloads::check_source("/api/account/me").is_err());
        assert!(downloads::source_path("file", "../etc").is_err());
        assert!(downloads::source_path("file", "").is_err());
    }

    #[test]
    fn audio_sent_as_file_is_allowed() {
        let _g = LOCK.lock().unwrap();
        fresh("mp3");
        assert_eq!(downloads::source_path("file", "ab12").unwrap(), "/api/chat/file/ab12");
        let p = part_with("file", "ab12", b"ID3....");
        let e = downloads::finish("file", "ab12", "bài hát.mp3", "audio/mpeg", &p).unwrap();
        assert_eq!(e.rel, "files/bài hát.mp3");
        assert!(downloads::abs_path(&e).unwrap().is_file());
    }

    #[test]
    fn sources_by_kind() {
        let _g = LOCK.lock().unwrap();
        fresh("src");
        assert_eq!(downloads::source_path("img", "i1").unwrap(), "/api/chat/image-thumb/i1?orig=1");
        assert_eq!(downloads::source_path("video", "v1").unwrap(), "/api/chat/video/v1");
    }

    #[test]
    fn finish_puts_each_kind_in_its_folder_and_dedupes() {
        let _g = LOCK.lock().unwrap();
        fresh("kinds");
        let a = downloads::finish("img", "i1", "", "image/png", &part_with("img", "i1", b"png")).unwrap();
        assert!(a.rel.starts_with("images/anh-i1.") && a.rel.ends_with(".png"), "{}", a.rel);
        let v = downloads::finish("video", "v1", "clip.mp4", "video/mp4", &part_with("video", "v1", b"vid")).unwrap();
        assert_eq!(v.rel, "videos/clip.mp4");
        let f1 = downloads::finish("file", "f1", "bao cao.pdf", "", &part_with("file", "f1", b"x1")).unwrap();
        let f2 = downloads::finish("file", "f2", "bao cao.pdf", "", &part_with("file", "f2", b"x22")).unwrap();
        assert_eq!(f1.rel, "files/bao cao.pdf");
        assert_eq!(f2.rel, "files/bao cao (2).pdf");
        assert_eq!(downloads::find("file", "f2").unwrap().size, 3);
        assert_eq!(downloads::list().len(), 4);
        assert_eq!(downloads::total_bytes(), 3 + 3 + 2 + 3);
    }

    #[test]
    fn empty_download_rejected() {
        let _g = LOCK.lock().unwrap();
        fresh("empty");
        let p = part_with("file", "e1", b"");
        assert!(downloads::finish("file", "e1", "a.txt", "", &p).is_err());
        assert!(downloads::find("file", "e1").is_none());
    }

    #[test]
    fn index_survives_restart_and_drops_missing_files() {
        let _g = LOCK.lock().unwrap();
        let d = fresh("restart");
        downloads::finish("file", "r1", "a.txt", "", &part_with("file", "r1", b"aa")).unwrap();
        let b = downloads::finish("file", "r2", "b.txt", "", &part_with("file", "r2", b"bb")).unwrap();
        downloads::set_exported(&b.key, "Download/zFamily/b.txt");
        downloads::init(d.clone()).unwrap(); // "khởi động lại"
        assert_eq!(downloads::list().len(), 2);
        assert_eq!(downloads::find("file", "r2").unwrap().exported, "Download/zFamily/b.txt");
        std::fs::remove_file(d.join("files/a.txt")).unwrap(); // người dùng xoá tệp bằng trình quản lý
        assert!(downloads::find("file", "r1").is_none());
        downloads::init(d).unwrap();
        assert_eq!(downloads::list().len(), 1);
    }

    #[test]
    fn remove_and_clear() {
        let _g = LOCK.lock().unwrap();
        let d = fresh("rm");
        let e = downloads::finish("file", "d1", "a.txt", "", &part_with("file", "d1", b"aa")).unwrap();
        downloads::finish("file", "d2", "b.txt", "", &part_with("file", "d2", b"bb")).unwrap();
        assert!(downloads::remove(&e.key));
        assert!(!d.join("files/a.txt").exists());
        assert!(!downloads::remove(&e.key));
        assert_eq!(downloads::clear_all(), 1);
        assert!(downloads::list().is_empty());
    }

    #[test]
    fn tampered_index_cannot_escape_store() {
        let _g = LOCK.lock().unwrap();
        let d = fresh("escape");
        std::fs::write(d.join("secret.txt"), b"s").unwrap();
        let bad = r#"[{"key":"file:x","k":"file","id":"x","name":"s","size":1,"mime":"","rel":"../secret.txt","saved_at":1,"exported":""}]"#;
        std::fs::write(d.join("index.json"), bad).unwrap();
        downloads::init(d.clone()).unwrap();
        assert!(downloads::list().is_empty());
        assert!(d.join("secret.txt").exists());
    }

    #[test]
    fn names() {
        assert_eq!(downloads::sanitize_name("a/b\\c:d*e?.txt"), "a_b_c_d_e_.txt");
        assert_eq!(downloads::sanitize_name("  ..  "), "");
        let long = format!("{}.pdf", "x".repeat(300));
        let s = downloads::sanitize_name(&long);
        assert!(s.chars().count() <= 124 && s.ends_with(".pdf"));
        assert_eq!(downloads::split_ext("a.tar.gz"), ("a.tar".into(), ".gz".into()));
        assert_eq!(downloads::split_ext(".bashrc"), (".bashrc".into(), "".into()));
        assert_eq!(downloads::split_ext("noext"), ("noext".into(), "".into()));
        assert_eq!(downloads::display_name(Kind::File, "id1234567890", "", "application/pdf"), "tep-id123456.pdf");
        assert_eq!(downloads::display_name(Kind::Video, "v", "clip", "video/mp4"), "clip.mp4");
        assert_eq!(Kind::from_att("voice"), None);
    }

    #[test]
    fn content_disposition() {
        use downloads::parse_disposition as p;
        assert_eq!(p("attachment; filename=\"a b.pdf\"").as_deref(), Some("a b.pdf"));
        assert_eq!(p("attachment; filename=\"x.txt\"; filename*=UTF-8''b%C3%A1o%20c%C3%A1o.txt").as_deref(), Some("báo cáo.txt"));
        assert_eq!(p("attachment; filename*=UTF-8''%E2%9C%93.png").as_deref(), Some("✓.png"));
        assert_eq!(p("inline"), None);
        assert_eq!(p("attachment; filename*=UTF-8''%zz.png").as_deref(), Some("%zz.png"));
    }

    // ───── chia khối ─────
    #[test]
    fn plan_covers_file_exactly() {
        let mb = 1024 * 1024u64;
        let p = chunkup::plan(100 * mb + 5, chunkup::CHUNK);
        assert_eq!(p.len(), 13);
        assert_eq!(p[0], (0, 8 * mb));
        assert_eq!(p.last().unwrap().1, 4 * mb + 5);
        assert_eq!(p.iter().map(|x| x.1).sum::<u64>(), 100 * mb + 5);
        for w in p.windows(2) {
            assert_eq!(w[0].0 + w[0].1, w[1].0);
        }
        assert!(chunkup::plan(0, 8).is_empty());
        assert_eq!(chunkup::plan(8, 8), vec![(0, 8)]);
    }

    #[test]
    fn missing_detects_gaps_and_wrong_sizes() {
        let p = chunkup::plan(30, 10);
        assert_eq!(chunkup::missing(&p, &[]), vec![0, 1, 2]);
        assert_eq!(chunkup::missing(&p, &[(0, 10), (2, 10)]), vec![1]);
        assert_eq!(chunkup::missing(&p, &[(0, 10), (1, 4), (2, 10)]), vec![1]); // khối dở dang gửi lại
        assert!(chunkup::missing(&p, &[(0, 10), (1, 10), (2, 10)]).is_empty());
    }

    #[test]
    fn limits() {
        assert!(chunkup::check_len(0).is_err());
        assert!(chunkup::check_len(chunkup::FILE_MAX).is_ok());
        assert!(chunkup::check_len(chunkup::FILE_MAX + 1).is_err());
        assert!(chunkup::plan(chunkup::FILE_MAX, chunkup::CHUNK).len() <= chunkup::MAX_PARTS);
        assert!(chunkup::SINGLE_MAX < 100 * 1024 * 1024); // dưới trần 100 MB của Cloudflare Free
        assert!(chunkup::CHUNK <= 16 * 1024 * 1024); // trần khối của máy chủ
    }

    #[test]
    fn ids_valid_for_server() {
        let a = chunkup::new_id("x.zip");
        let b = chunkup::new_id("x.zip");
        assert_eq!(a.len(), 32);
        assert!(a.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()));
        assert_ne!(a, b);
        assert_eq!((1..8).map(chunkup::backoff_secs).collect::<Vec<_>>(), vec![2, 4, 8, 15, 15, 15, 15]);
    }
}
