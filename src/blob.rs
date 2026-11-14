//! Nội dung tải về: nhỏ thì giữ trong RAM, lớn (> 16 MB) thì tự đổ xuống tệp tạm trên đĩa —
//! nhờ vậy xem được ảnh tới 1 GB mà RAM không phải chứa nguyên tệp (bộ giải mã đọc thẳng từ đĩa).
//! Tệp tạm tự xoá khi `Blob` bị thả (Drop) và khi tải lỗi/bị huỷ.

use crate::apierr::ApiErr;
use std::fs::File;
use std::io::{BufRead, BufReader, Cursor, ErrorKind, Read, Seek, Write};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};

/// Quá ngưỡng này thì chuyển từ RAM sang đĩa
const SPILL: usize = 16 * 1024 * 1024;

pub trait ReadSeek: BufRead + Seek {}
impl<T: BufRead + Seek> ReadSeek for T {}

pub enum Blob {
    Mem(Vec<u8>),
    Disk(PathBuf, u64),
}

impl Drop for Blob {
    fn drop(&mut self) {
        if let Blob::Disk(p, _) = self {
            let _ = std::fs::remove_file(&*p);
        }
    }
}

impl Blob {
    pub fn len(&self) -> u64 {
        match self {
            Blob::Mem(v) => v.len() as u64,
            Blob::Disk(_, n) => *n,
        }
    }

    /// Mở một con trỏ đọc mới từ đầu tệp (gọi nhiều lần được)
    pub fn open(&self) -> std::io::Result<Box<dyn ReadSeek + '_>> {
        Ok(match self {
            Blob::Mem(v) => Box::new(Cursor::new(&v[..])),
            Blob::Disk(p, _) => Box::new(BufReader::with_capacity(256 * 1024, File::open(p)?)),
        })
    }

    /// 64 byte đầu — đủ để nhận ra định dạng
    pub fn head(&self) -> Vec<u8> {
        let mut h = Vec::new();
        if let Ok(mut r) = self.open() {
            let _ = r.by_ref().take(64).read_to_end(&mut h);
        }
        h
    }
}

// ───────────── tệp tạm ─────────────

static SEQ: AtomicU64 = AtomicU64::new(0);

fn tmp_dir() -> PathBuf {
    crate::store::data_dir()
        .map(|d| d.join("dl"))
        .unwrap_or_else(|| std::env::temp_dir().join("zfamily-dl"))
}

pub fn tmp_file() -> std::io::Result<PathBuf> {
    let d = tmp_dir();
    std::fs::create_dir_all(&d)?;
    let n = SEQ.fetch_add(1, Ordering::Relaxed);
    let t = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0);
    Ok(d.join(format!("{}-{}.part", t, n)))
}

/// Dọn tệp tạm sót lại từ lần chạy trước (app bị tắt giữa lúc đang tải)
pub fn purge_tmp() {
    if let Ok(rd) = std::fs::read_dir(tmp_dir()) {
        for e in rd.flatten() {
            let _ = std::fs::remove_file(e.path());
        }
    }
}

// ───────────── đọc thân phản hồi ─────────────

/// Đọc hết `rd`, tối đa `max` byte.
/// `hook(đã_nhận, tổng_khai_báo)` gọi sau mỗi khối 64 KB; trả `false` = huỷ.
pub fn drain(
    mut rd: impl Read,
    declared: Option<u64>,
    max: u64,
    hook: &mut dyn FnMut(u64, Option<u64>) -> bool,
) -> Result<Blob, ApiErr> {
    let mut path: Option<PathBuf> = None;
    let res = drain_inner(&mut rd, declared, max, hook, &mut path);
    if res.is_err() {
        if let Some(p) = path {
            let _ = std::fs::remove_file(p);
        }
    }
    res
}

fn disk_err(e: std::io::Error) -> ApiErr {
    ApiErr::Disk(e.to_string())
}

fn drain_inner(
    rd: &mut dyn Read,
    declared: Option<u64>,
    max: u64,
    hook: &mut dyn FnMut(u64, Option<u64>) -> bool,
    path: &mut Option<PathBuf>,
) -> Result<Blob, ApiErr> {
    let mut chunk = vec![0u8; 64 * 1024];
    let mut mem: Vec<u8> = Vec::with_capacity(declared.map(|n| n.min(SPILL as u64) as usize).unwrap_or(0));
    let mut file: Option<File> = None;
    let mut total = 0u64;
    if !hook(0, declared) {
        return Err(ApiErr::Cancelled);
    }
    loop {
        let n = match rd.read(&mut chunk) {
            Ok(0) => break,
            Ok(n) => n,
            Err(e) if e.kind() == ErrorKind::Interrupted => continue,
            Err(e) => return Err(ApiErr::Net(e.to_string())),
        };
        total += n as u64;
        if total > max {
            return Err(ApiErr::TooBig(total));
        }
        match file.as_mut() {
            Some(f) => f.write_all(&chunk[..n]).map_err(disk_err)?,
            None => {
                mem.extend_from_slice(&chunk[..n]);
                if mem.len() > SPILL {
                    let p = tmp_file().map_err(disk_err)?;
                    let mut f = File::create(&p).map_err(disk_err)?;
                    *path = Some(p); // ghi nhận ngay sau khi tạo → lỗi về sau vẫn dọn được
                    f.write_all(&mem).map_err(disk_err)?;
                    mem = Vec::new();
                    file = Some(f);
                }
            }
        }
        if !hook(total, declared) {
            return Err(ApiErr::Cancelled);
        }
    }
    if let Some(d) = declared {
        if d != total {
            return Err(ApiErr::Net("tải thiếu dữ liệu".into()));
        }
    }
    match file {
        Some(mut f) => {
            f.flush().map_err(disk_err)?;
            drop(f);
            match path.take() {
                Some(p) => Ok(Blob::Disk(p, total)),
                None => Err(ApiErr::Disk("mất tệp tạm".into())),
            }
        }
        None => Ok(Blob::Mem(mem)),
    }
}
