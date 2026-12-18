//! Kế hoạch upload chia khối (API.md mục 5, `src/Server/Chat/chat-upload.js`).

pub const MAX_PARTS: u32 = 400;
/// trần mỗi tệp của server (CHAT_MAX_*_BYTES = 1 GB)
pub const MAX_FILE: u64 = 1024 * 1024 * 1024;
pub const MAX_PART_BYTES: u64 = 16 * 1024 * 1024;

#[derive(Debug, PartialEq, Eq)]
pub enum UploadError {
    BadId,
    Empty,
    TooBig,
}

/// Cỡ khối: tệp nhỏ dùng khối nhỏ để tiến trình mượt, tệp lớn dùng khối lớn để ít request.
pub fn part_size(total: u64) -> u64 {
    const MB: u64 = 1024 * 1024;
    if total <= 64 * MB {
        4 * MB
    } else if total <= 256 * MB {
        8 * MB
    } else {
        16 * MB
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct UploadPlan {
    pub u: String,
    pub total: u64,
    pub part_size: u64,
    pub n: u32,
}

fn valid_u(u: &str) -> bool {
    (16..=32).contains(&u.len()) && u.bytes().all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

impl UploadPlan {
    /// `u` = 16–32 ký tự hex do Kotlin sinh (SecureRandom) một lần cho mỗi tệp và lưu để tiếp tục sau khi rớt mạng.
    pub fn new(u: &str, total: u64) -> Result<UploadPlan, UploadError> {
        if !valid_u(u) {
            return Err(UploadError::BadId);
        }
        if total == 0 {
            return Err(UploadError::Empty);
        }
        if total > MAX_FILE {
            return Err(UploadError::TooBig);
        }
        let ps = part_size(total);
        let n = total.div_ceil(ps) as u32;
        debug_assert!(n <= MAX_PARTS && ps <= MAX_PART_BYTES);
        Ok(UploadPlan { u: u.to_string(), total, part_size: ps, n })
    }

    /// (vị trí đầu, độ dài) của khối `i`
    pub fn range(&self, i: u32) -> Option<(u64, u64)> {
        if i >= self.n {
            return None;
        }
        let start = i as u64 * self.part_size;
        Some((start, self.part_size.min(self.total - start)))
    }

    /// Khối cần gửi (lại) theo `upload-status`: thiếu, hoặc có nhưng sai cỡ (khối dở dang).
    pub fn missing(&self, have: &[(u32, u64)]) -> Vec<u32> {
        (0..self.n)
            .filter(|&i| {
                let want = self.range(i).map(|r| r.1).unwrap_or(0);
                !have.iter().any(|&(hi, sz)| hi == i && sz == want)
            })
            .collect()
    }

    /// Đường dẫn gửi khối `i`
    pub fn part_path(&self, kind: &str, i: u32) -> String {
        format!("/api/chat/upload-part?k={}&u={}&i={}&n={}", kind, self.u, i, self.n)
    }

    /// Tiến trình 0..=100 theo số byte đã chắc chắn lên server
    pub fn percent(&self, have: &[(u32, u64)]) -> u8 {
        let done: u64 = (0..self.n)
            .filter_map(|i| self.range(i).map(|r| (i, r.1)))
            .filter(|&(i, want)| have.iter().any(|&(hi, sz)| hi == i && sz == want))
            .map(|(_, w)| w)
            .sum();
        (done * 100 / self.total) as u8
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    const U: &str = "0123456789abcdef";

    #[test]
    fn part_sizes_and_counts() {
        let mb = 1024 * 1024;
        assert_eq!(part_size(1), 4 * mb);
        assert_eq!(part_size(64 * mb), 4 * mb);
        assert_eq!(part_size(64 * mb + 1), 8 * mb);
        assert_eq!(part_size(300 * mb), 16 * mb);
        let p = UploadPlan::new(U, MAX_FILE).unwrap();
        assert_eq!(p.n, 64);
        assert!(p.n <= MAX_PARTS);
        let p = UploadPlan::new(U, 3 * mb + 123).unwrap();
        assert_eq!((p.n, p.part_size), (1, 4 * mb));
    }

    #[test]
    fn ranges_cover_file_exactly() {
        for total in [1u64, 4 * 1024 * 1024, 4 * 1024 * 1024 + 1, 70_000_000, 300_000_000, MAX_FILE] {
            let p = UploadPlan::new(U, total).unwrap();
            let mut at = 0;
            for i in 0..p.n {
                let (s, l) = p.range(i).unwrap();
                assert_eq!(s, at);
                assert!(l > 0 && l <= p.part_size);
                at += l;
            }
            assert_eq!(at, total);
            assert!(p.range(p.n).is_none());
        }
    }

    #[test]
    fn validation() {
        assert_eq!(UploadPlan::new("xyz", 5), Err(UploadError::BadId));
        assert_eq!(UploadPlan::new("0123456789ABCDEF", 5), Err(UploadError::BadId));
        assert_eq!(UploadPlan::new(&"a".repeat(33), 5), Err(UploadError::BadId));
        assert_eq!(UploadPlan::new(U, 0), Err(UploadError::Empty));
        assert_eq!(UploadPlan::new(U, MAX_FILE + 1), Err(UploadError::TooBig));
    }

    #[test]
    fn resume_after_partial() {
        let mb = 1024 * 1024u64;
        let p = UploadPlan::new(U, 10 * mb).unwrap(); // 3 khối: 4,4,2
        assert_eq!(p.n, 3);
        assert_eq!(p.missing(&[]), vec![0, 1, 2]);
        assert_eq!(p.missing(&[(0, 4 * mb), (2, 2 * mb)]), vec![1]);
        // khối 1 có nhưng dở dang (2 MB thay vì 4) → gửi lại
        assert_eq!(p.missing(&[(0, 4 * mb), (1, 2 * mb), (2, 2 * mb)]), vec![1]);
        assert!(p.missing(&[(0, 4 * mb), (1, 4 * mb), (2, 2 * mb)]).is_empty());
        assert_eq!(p.percent(&[(0, 4 * mb)]), 40);
        assert_eq!(p.percent(&[(0, 4 * mb), (1, 4 * mb), (2, 2 * mb)]), 100);
        assert_eq!(p.part_path("file", 1), "/api/chat/upload-part?k=file&u=0123456789abcdef&i=1&n=3");
    }
}
