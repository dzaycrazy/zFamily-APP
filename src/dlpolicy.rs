//! Luật tải tệp theo CÀI ĐẶT của người dùng (kế hoạch P3 phần 18): "chỉ tải bằng Wi-Fi" + "trần dung lượng mỗi tệp".
//!
//! Chỉ dùng `std` → test được bằng `rustc --edition 2021 --test src/dlpolicy.rs`. Việc đọc loại mạng là của Java (`net_type`),
//! việc lưu cài đặt là của `store.rs`, việc hiện bảng chọn là của `app/dl.rs`; module này chỉ quyết định CHO / KHÔNG CHO tải và nói lý do.

/// Các mức trần (MB) xoay vòng khi chạm dòng "Trần dung lượng". 0 = không giới hạn (tới trần cứng 1 GB của máy chủ).
pub const CAPS_MB: [u64; 5] = [0, 50, 100, 500, 1024];

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub struct Policy {
    /// true = chỉ tải khi đang dùng Wi-Fi (hoặc mạng không tính cước như Ethernet)
    pub wifi_only: bool,
    /// trần mỗi tệp, đơn vị MB; 0 = không giới hạn
    pub cap_mb: u64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Net {
    Wifi,
    Cellular,
    /// không có mạng
    Offline,
    /// không biết (máy tính chạy thử / Java không trả lời) → KHÔNG chặn, vì chặn nhầm tệ hơn lỡ tải bằng 4G
    Unknown,
}

impl Net {
    /// Chuỗi Java `net_type` trả về: `wifi` | `ethernet` | `cellular` | `offline` | `other`
    pub fn parse(s: &str) -> Net {
        match s.trim() {
            "wifi" | "ethernet" => Net::Wifi,
            "cellular" => Net::Cellular,
            "offline" => Net::Offline,
            _ => Net::Unknown,
        }
    }
}

fn mb_text(mb: u64) -> String {
    if mb >= 1024 && mb % 1024 == 0 {
        format!("{} GB", mb / 1024)
    } else {
        format!("{} MB", mb)
    }
}

/// Nhãn của 1 mức trần
pub fn cap_label(cap_mb: u64) -> String {
    if cap_mb == 0 {
        "Không giới hạn".into()
    } else {
        mb_text(cap_mb)
    }
}

/// Mức trần kế tiếp khi chạm dòng cài đặt (giá trị lạ → mức lớn hơn gần nhất, hết thì về 0)
pub fn next_cap(cur: u64) -> u64 {
    match CAPS_MB.iter().position(|c| *c == cur) {
        Some(i) => CAPS_MB[(i + 1) % CAPS_MB.len()],
        None => CAPS_MB.iter().copied().find(|c| *c > cur).unwrap_or(0),
    }
}

/// Trần theo byte (None = không giới hạn)
pub fn cap_bytes(p: &Policy) -> Option<u64> {
    if p.cap_mb == 0 {
        None
    } else {
        Some(p.cap_mb.saturating_mul(1024 * 1024))
    }
}

/// Số byte tối đa cho 1 lượt tải: trần của người dùng, nhưng không vượt trần cứng `hard_max` của máy chủ
pub fn effective_max(p: &Policy, hard_max: u64) -> u64 {
    cap_bytes(p).map_or(hard_max, |c| c.min(hard_max))
}

/// Có được tải bằng mạng hiện tại không?
pub fn check_net(p: &Policy, net: Net) -> Result<(), String> {
    match (p.wifi_only, net) {
        (_, Net::Offline) => Err("Không có mạng".into()),
        (true, Net::Cellular) => Err("Đang dùng dữ liệu di động — bạn đã đặt chỉ tải bằng Wi-Fi (đổi ở Hồ sơ → Tệp đã tải → Cài đặt)".into()),
        _ => Ok(()),
    }
}

/// Có được tải 1 tệp cỡ `size` byte không? `size` = 0 nghĩa là chưa biết → cho qua (sẽ chặn lại khi máy chủ báo cỡ thật, xem `too_big_text`)
pub fn check_size(p: &Policy, size: u64) -> Result<(), String> {
    match cap_bytes(p) {
        Some(c) if size > c => Err(too_big_text(p, size)),
        _ => Ok(()),
    }
}

/// Câu báo khi tệp vượt trần
pub fn too_big_text(p: &Policy, size: u64) -> String {
    format!("Tệp {} vượt trần {} bạn đã đặt (đổi ở Hồ sơ → Tệp đã tải → Cài đặt)", human(size), cap_label(p.cap_mb))
}

/// Cỡ dễ đọc (giống `fmt::bytes` nhưng độc lập để test không cần module khác)
fn human(n: u64) -> String {
    const U: [&str; 4] = ["B", "KB", "MB", "GB"];
    let mut v = n as f64;
    let mut i = 0;
    while v >= 1024.0 && i < 3 {
        v /= 1024.0;
        i += 1;
    }
    if i == 0 {
        format!("{} B", n)
    } else {
        format!("{:.1} {}", v, U[i]).replace(".0 ", " ")
    }
}

/// Dòng mô tả cho bảng cài đặt
pub fn wifi_label(p: &Policy) -> String {
    format!("Chỉ tải bằng Wi-Fi: {}", if p.wifi_only { "BẬT" } else { "TẮT" })
}
pub fn cap_row_label(p: &Policy) -> String {
    format!("Trần dung lượng mỗi tệp: {}", cap_label(p.cap_mb))
}

#[cfg(test)]
mod tests {
    use super::*;
    const MB: u64 = 1024 * 1024;

    #[test]
    fn mac_dinh_khong_chan_gi() {
        let p = Policy::default();
        for n in [Net::Wifi, Net::Cellular, Net::Unknown] {
            assert!(check_net(&p, n).is_ok());
        }
        assert!(check_size(&p, 5_000 * MB).is_ok());
        assert_eq!(cap_bytes(&p), None);
        assert_eq!(effective_max(&p, 1100 * MB), 1100 * MB);
    }

    #[test]
    fn chi_wifi() {
        let p = Policy { wifi_only: true, cap_mb: 0 };
        assert!(check_net(&p, Net::Wifi).is_ok());
        assert!(check_net(&p, Net::Cellular).unwrap_err().contains("Wi-Fi"));
        // không biết loại mạng → không chặn nhầm
        assert!(check_net(&p, Net::Unknown).is_ok());
        // mất mạng luôn báo mất mạng, kể cả khi không bật chỉ-Wi-Fi
        assert_eq!(check_net(&p, Net::Offline).unwrap_err(), "Không có mạng");
        assert_eq!(check_net(&Policy::default(), Net::Offline).unwrap_err(), "Không có mạng");
    }

    #[test]
    fn phan_tich_loai_mang() {
        assert_eq!(Net::parse("wifi"), Net::Wifi);
        assert_eq!(Net::parse("ethernet\n"), Net::Wifi);
        assert_eq!(Net::parse("cellular"), Net::Cellular);
        assert_eq!(Net::parse("offline"), Net::Offline);
        assert_eq!(Net::parse("other"), Net::Unknown);
        assert_eq!(Net::parse(""), Net::Unknown);
    }

    #[test]
    fn tran_dung_luong() {
        let p = Policy { wifi_only: false, cap_mb: 100 };
        assert_eq!(cap_bytes(&p), Some(100 * MB));
        assert!(check_size(&p, 100 * MB).is_ok()); // đúng bằng trần: cho
        assert!(check_size(&p, 100 * MB + 1).is_err());
        assert!(check_size(&p, 0).is_ok()); // chưa biết cỡ → cho qua
        let m = check_size(&p, 250 * MB).unwrap_err();
        assert!(m.contains("250 MB") && m.contains("100 MB"), "{}", m);
        // trần của người dùng không vượt trần cứng
        assert_eq!(effective_max(&p, 1100 * MB), 100 * MB);
        assert_eq!(effective_max(&Policy { wifi_only: false, cap_mb: 4096 }, 1100 * MB), 1100 * MB);
    }

    #[test]
    fn xoay_vong_muc_tran() {
        assert_eq!(next_cap(0), 50);
        assert_eq!(next_cap(50), 100);
        assert_eq!(next_cap(100), 500);
        assert_eq!(next_cap(500), 1024);
        assert_eq!(next_cap(1024), 0); // hết vòng → không giới hạn
        // giá trị lạ trong tệp cài đặt (sửa tay / bản cũ) → mức lớn hơn gần nhất; quá lớn → 0
        assert_eq!(next_cap(70), 100);
        assert_eq!(next_cap(99_999), 0);
        // đi đủ vòng quay về đúng chỗ
        let mut c = 0;
        for _ in 0..CAPS_MB.len() {
            c = next_cap(c);
        }
        assert_eq!(c, 0);
    }

    #[test]
    fn nhan() {
        assert_eq!(cap_label(0), "Không giới hạn");
        assert_eq!(cap_label(50), "50 MB");
        assert_eq!(cap_label(1024), "1 GB");
        assert_eq!(wifi_label(&Policy { wifi_only: true, cap_mb: 0 }), "Chỉ tải bằng Wi-Fi: BẬT");
        assert_eq!(wifi_label(&Policy::default()), "Chỉ tải bằng Wi-Fi: TẮT");
        assert_eq!(cap_row_label(&Policy { wifi_only: false, cap_mb: 500 }), "Trần dung lượng mỗi tệp: 500 MB");
        assert_eq!(human(1536), "1.5 KB");
        assert_eq!(human(2 * MB), "2 MB");
        assert_eq!(human(999), "999 B");
    }

    #[test]
    fn khong_tran_so() {
        let p = Policy { wifi_only: false, cap_mb: u64::MAX };
        assert_eq!(cap_bytes(&p), Some(u64::MAX));
        assert_eq!(effective_max(&p, 5), 5);
    }
}
