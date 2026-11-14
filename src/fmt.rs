//! Định dạng giờ/ngày theo giờ Việt Nam (UTC+7) — khớp chat-time.js của web.

const VN_OFFSET_MS: i64 = 7 * 3600 * 1000;

pub fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn day_index(ts: i64) -> i64 {
    (ts + VN_OFFSET_MS).div_euclid(86_400_000)
}

/// (năm, tháng 1-12, ngày) từ số ngày kể từ 1970-01-01 (thuật toán civil_from_days)
fn civil(days: i64) -> (i64, i64, i64) {
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    (if m <= 2 { y + 1 } else { y }, m, d)
}

pub fn clock(ts: i64) -> String {
    let m = (ts + VN_OFFSET_MS).div_euclid(60_000).rem_euclid(1440);
    format!("{:02}:{:02}", m / 60, m % 60)
}

/// Giờ trong ngày nếu là hôm nay, "Hôm qua", còn lại dd/mm — dùng cho danh sách đoạn chat
pub fn list_time(ts: i64) -> String {
    if ts <= 0 {
        return String::new();
    }
    let diff = day_index(now_ms()) - day_index(ts);
    if diff <= 0 {
        clock(ts)
    } else if diff == 1 {
        "Hôm qua".into()
    } else {
        let (_, m, d) = civil(day_index(ts));
        format!("{:02}/{:02}", d, m)
    }
}

/// Nhãn ngăn cách ngày trong khung chat
pub fn day_label(ts: i64) -> String {
    let diff = day_index(now_ms()) - day_index(ts);
    if diff <= 0 {
        "Hôm nay".into()
    } else if diff == 1 {
        "Hôm qua".into()
    } else {
        let (y, m, d) = civil(day_index(ts));
        format!("{:02}/{:02}/{}", d, m, y)
    }
}

pub fn same_day(a: i64, b: i64) -> bool {
    day_index(a) == day_index(b)
}

/// "Vừa xong" / "N phút trước" / "N giờ trước" — kiểu Facebook, dùng cho Story (tự hết hạn sau 24h nên hiếm khi cần hơn)
pub fn ago(ts: i64) -> String {
    if ts <= 0 {
        return String::new();
    }
    let diff_s = (now_ms() - ts).max(0) / 1000;
    if diff_s < 60 {
        "Vừa xong".into()
    } else if diff_s < 3600 {
        format!("{} phút trước", diff_s / 60)
    } else if diff_s < 86_400 {
        format!("{} giờ trước", diff_s / 3600)
    } else {
        list_time(ts)
    }
}

pub fn duration(sec: f64) -> String {
    let s = sec.max(0.0).round() as i64;
    format!("{}:{:02}", s / 60, s % 60)
}

/// "512 B", "1,5 MB", "1,0 GB" — dùng dấu phẩy thập phân kiểu Việt Nam
pub fn bytes(n: u64) -> String {
    const U: [&str; 4] = ["B", "KB", "MB", "GB"];
    let mut v = n as f64;
    let mut i = 0usize;
    while v >= 1024.0 && i < 3 {
        v /= 1024.0;
        i += 1;
    }
    if i == 0 {
        format!("{} B", n)
    } else {
        format!("{:.1} {}", v, U[i]).replace('.', ",")
    }
}
