//! Bộ chọn chất lượng cuộc gọi video: thang độ phân giải/fps/bitrate (180p → 4K), chọn theo MÁY + MẠNG, có độ trễ (histeresis)
//! để không nhấp nháy: giảm nhanh khi mạng xấu, tăng chậm từng nấc khi mạng ổn định.
//!
//! Lõi chỉ QUYẾT ĐỊNH. Kotlin đo (WebRTC `getStats`: availableOutgoingBitrate, RTT, mất gói, qualityLimitationReason) rồi áp
//! kết quả bằng `RtpParameters` (`maxBitrateBps`, `maxFramerate`, `scaleResolutionDownBy`) và `VideoCapturer.changeCaptureFormat`.
//!
//! Lưu ý thực tế: cuộc gọi hiện tại là 1-1 ngang hàng (P2P/TURN), server không có SFU. Simulcast/SVC chỉ có ý nghĩa khi có SFU
//! (gọi nhóm); với 1-1, mã hoá MỘT luồng và hạ dần chất lượng là cách đúng. Máy web phía bên kia hiện chỉ gửi tối đa 2 Mbps
//! (`callTuneSenders`), nên 2K/4K chỉ xuất hiện ở chiều gửi của app native.

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Rung {
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub max_bitrate_kbps: u32,
}

/// Từ thấp lên cao. Bitrate theo khuyến nghị thực tế cho H.264/VP8; VP9/AV1 có thể dùng ít hơn (Kotlin tự nhân hệ số codec).
pub const LADDER: [Rung; 7] = [
    Rung { width: 320, height: 180, fps: 15, max_bitrate_kbps: 150 },
    Rung { width: 640, height: 360, fps: 24, max_bitrate_kbps: 500 },
    Rung { width: 960, height: 540, fps: 30, max_bitrate_kbps: 1_000 },
    Rung { width: 1280, height: 720, fps: 30, max_bitrate_kbps: 2_000 },
    Rung { width: 1920, height: 1080, fps: 30, max_bitrate_kbps: 4_000 },
    Rung { width: 2560, height: 1440, fps: 30, max_bitrate_kbps: 8_000 },
    Rung { width: 3840, height: 2160, fps: 30, max_bitrate_kbps: 16_000 },
];

const R540: usize = 2;
const R720: usize = 3;

/// Giới hạn của máy, do Kotlin điền (MediaCodecList, camera, PowerManager, DataSaver…).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Caps {
    /// chiều cao lớn nhất mà bộ mã hoá phần cứng của máy chịu được ở 30 fps (vd. 1080, 1440, 2160)
    pub max_encode_height: u32,
    /// chiều cao lớn nhất camera quay được
    pub max_camera_height: u32,
    pub battery_saver: bool,
    /// nhiệt độ cao (THERMAL_STATUS_MODERATE trở lên)
    pub thermal_throttled: bool,
    /// đang dùng dữ liệu di động tính cước / chế độ tiết kiệm dữ liệu
    pub metered: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Policy {
    /// cho phép HD trên mạng tính cước (người dùng chọn)
    pub allow_hd_on_metered: bool,
    /// trần do người dùng đặt (0 = không trần), tính bằng chiều cao
    pub user_max_height: u32,
}

impl Default for Policy {
    fn default() -> Self {
        Policy { allow_hd_on_metered: false, user_max_height: 0 }
    }
}

/// Một lần đo từ `getStats` (khoảng 1 giây một lần).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Sample {
    pub rtt_ms: u32,
    /// mất gói theo phần nghìn (50 = 5%)
    pub loss_permille: u32,
    /// `availableOutgoingBitrate` (kbps); 0 = chưa biết
    pub avail_out_kbps: u32,
    /// `qualityLimitationReason == "cpu"`
    pub cpu_limited: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Plan {
    pub rung_index: usize,
    pub rung: Rung,
    pub reason: Reason,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Reason {
    Start,
    DeviceCeiling,
    BadNetwork,
    NetworkCollapsed,
    CpuLimited,
    Recovered,
}

/// Bậc cao nhất được phép theo MÁY + chính sách (không tính mạng).
pub fn ceiling(caps: &Caps, policy: &Policy) -> usize {
    let mut max_h = caps.max_encode_height.min(caps.max_camera_height);
    if policy.user_max_height > 0 {
        max_h = max_h.min(policy.user_max_height);
    }
    let mut idx = LADDER.iter().rposition(|r| r.height <= max_h).unwrap_or(0);
    if caps.battery_saver || caps.thermal_throttled {
        idx = idx.min(R720);
    }
    if caps.metered && !policy.allow_hd_on_metered {
        idx = idx.min(R540);
    }
    idx
}

/// Bậc cao nhất mà băng thông gửi cho phép: cần dư 25% so với bitrate bậc và chỉ dùng tối đa 85% băng thông ước lượng.
fn rung_for_bandwidth(avail_kbps: u32, top: usize) -> usize {
    (0..=top)
        .rev()
        .find(|&i| (LADDER[i].max_bitrate_kbps as u64) * 125 <= (avail_kbps as u64) * 85)
        .unwrap_or(0)
}

fn is_bad(s: &Sample) -> bool {
    s.loss_permille >= 50 || s.rtt_ms >= 400 || s.cpu_limited
}

pub struct Controller {
    caps: Caps,
    policy: Policy,
    cur: usize,
    bad_streak: u32,
    good_since: Option<i64>,
    hold_until: i64,
}

/// Bao lâu tốt liên tục thì mới lên một nấc.
pub const UPGRADE_AFTER_MS: i64 = 10_000;
/// Sau khi vừa hạ, cấm lên trong khoảng này.
pub const HOLD_AFTER_DROP_MS: i64 = 15_000;

impl Controller {
    /// Bắt đầu thận trọng: tối đa 720p rồi leo dần theo mạng.
    pub fn new(caps: Caps, policy: Policy) -> Self {
        let start = ceiling(&caps, &policy).min(R720);
        Controller { caps, policy, cur: start, bad_streak: 0, good_since: None, hold_until: 0 }
    }

    pub fn current(&self) -> Plan {
        self.plan(self.cur, Reason::Start)
    }

    pub fn set_caps(&mut self, caps: Caps) {
        self.caps = caps;
    }

    pub fn set_policy(&mut self, policy: Policy) {
        self.policy = policy;
    }

    /// Kotlin chọn format camera gần nhất ≥ `rung.height`; nếu camera quay cao hơn bậc thì tự đặt `scaleResolutionDownBy` = cao_camera / rung.height.
    fn plan(&self, idx: usize, reason: Reason) -> Plan {
        Plan { rung_index: idx, rung: LADDER[idx], reason }
    }

    /// Đưa một lần đo; trả `Some(plan)` khi cần đổi bậc.
    pub fn on_sample(&mut self, now_ms: i64, s: Sample) -> Option<Plan> {
        let ceil = ceiling(&self.caps, &self.policy);
        if self.cur > ceil {
            self.cur = ceil;
            self.good_since = None;
            self.hold_until = now_ms + HOLD_AFTER_DROP_MS;
            return Some(self.plan(self.cur, Reason::DeviceCeiling));
        }
        let want = if s.avail_out_kbps == 0 { self.cur } else { rung_for_bandwidth(s.avail_out_kbps, ceil) };
        let bad = is_bad(&s);

        // sập mạnh: băng thông chỉ còn đủ cho thấp hơn ≥ 2 bậc → hạ ngay, không chờ
        if want + 2 <= self.cur {
            self.cur = want;
            return Some(self.drop_to(now_ms, Reason::NetworkCollapsed));
        }
        if bad || want < self.cur {
            self.bad_streak += 1;
            self.good_since = None;
            if self.bad_streak >= 2 && self.cur > 0 {
                let reason = if s.cpu_limited { Reason::CpuLimited } else { Reason::BadNetwork };
                self.cur -= 1;
                return Some(self.drop_to(now_ms, reason));
            }
            return None;
        }
        self.bad_streak = 0;
        if want > self.cur && now_ms >= self.hold_until {
            match self.good_since {
                None => self.good_since = Some(now_ms),
                Some(t) if now_ms - t >= UPGRADE_AFTER_MS => {
                    self.cur += 1;
                    self.good_since = None;
                    return Some(self.plan(self.cur, Reason::Recovered));
                }
                Some(_) => {}
            }
        } else {
            self.good_since = None;
        }
        None
    }

    fn drop_to(&mut self, now_ms: i64, reason: Reason) -> Plan {
        self.bad_streak = 0;
        self.good_since = None;
        self.hold_until = now_ms + HOLD_AFTER_DROP_MS;
        self.plan(self.cur, reason)
    }
}

/// Bitrate âm thanh Opus (kbps): 64 bình thường, hạ khi mạng yếu để tiếng không đứt.
pub fn audio_bitrate_kbps(avail_out_kbps: u32, loss_permille: u32, metered: bool) -> u32 {
    if (avail_out_kbps != 0 && avail_out_kbps < 120) || loss_permille >= 100 {
        24
    } else if (avail_out_kbps != 0 && avail_out_kbps < 300) || loss_permille >= 50 || metered {
        32
    } else {
        64
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn caps(h: u32) -> Caps {
        Caps { max_encode_height: h, max_camera_height: h, battery_saver: false, thermal_throttled: false, metered: false }
    }
    fn good(kbps: u32) -> Sample {
        Sample { rtt_ms: 40, loss_permille: 2, avail_out_kbps: kbps, cpu_limited: false }
    }
    fn run(c: &mut Controller, from: i64, secs: i64, s: Sample) -> Vec<(i64, Plan)> {
        (0..secs).filter_map(|i| c.on_sample(from + i * 1000, s).map(|p| (from + i * 1000, p))).collect()
    }

    #[test]
    fn ladder_is_monotonic() {
        for w in LADDER.windows(2) {
            assert!(w[0].height < w[1].height && w[0].max_bitrate_kbps < w[1].max_bitrate_kbps && w[0].fps <= w[1].fps);
        }
        for r in LADDER {
            assert_eq!(r.width * 9, r.height * 16, "16:9");
        }
    }

    #[test]
    fn ceiling_follows_device_and_policy() {
        assert_eq!(LADDER[ceiling(&caps(2160), &Policy::default())].height, 2160);
        assert_eq!(LADDER[ceiling(&caps(1080), &Policy::default())].height, 1080);
        assert_eq!(LADDER[ceiling(&caps(1200), &Policy::default())].height, 1080, "không có bậc 1200 → lấy bậc thấp hơn gần nhất");
        let mut c = caps(2160);
        c.max_camera_height = 1080;
        assert_eq!(LADDER[ceiling(&c, &Policy::default())].height, 1080, "camera chỉ quay 1080 thì không có 4K");
        let mut c = caps(2160);
        c.battery_saver = true;
        assert_eq!(LADDER[ceiling(&c, &Policy::default())].height, 720);
        let mut c = caps(2160);
        c.metered = true;
        assert_eq!(LADDER[ceiling(&c, &Policy::default())].height, 540);
        assert_eq!(LADDER[ceiling(&c, &Policy { allow_hd_on_metered: true, user_max_height: 0 })].height, 2160);
        assert_eq!(LADDER[ceiling(&caps(2160), &Policy { allow_hd_on_metered: false, user_max_height: 720 })].height, 720);
        assert_eq!(ceiling(&caps(100), &Policy::default()), 0, "máy yếu: vẫn có bậc thấp nhất");
    }

    #[test]
    fn starts_conservative_at_720p() {
        let c = Controller::new(caps(2160), Policy::default());
        assert_eq!(c.current().rung.height, 720);
        let c = Controller::new(caps(480), Policy::default());
        assert_eq!(c.current().rung.height, 360);
    }

    #[test]
    fn climbs_slowly_one_rung_per_10s_on_fat_pipe() {
        let mut c = Controller::new(caps(2160), Policy::default());
        let ev = run(&mut c, 0, 60, good(50_000));
        let heights: Vec<u32> = ev.iter().map(|(_, p)| p.rung.height).collect();
        assert_eq!(heights, vec![1080, 1440, 2160], "{heights:?}");
        // mỗi lần lên cách nhau >= 10 s
        assert!(ev.windows(2).all(|w| w[1].0 - w[0].0 >= UPGRADE_AFTER_MS));
        assert!(ev.iter().all(|(_, p)| p.reason == Reason::Recovered));
    }

    #[test]
    fn never_exceeds_bandwidth_budget() {
        // 3 Mbps khả dụng: bậc 1080p cần 4000*1.25=5000 > 3000*0.85=2550 → không bao giờ lên 1080
        let mut c = Controller::new(caps(2160), Policy::default());
        run(&mut c, 0, 120, good(3_000));
        assert!(c.current().rung.height <= 720);
        // 2550 kbps đủ cho 720p (2000*1.25 = 2500)
        assert_eq!(c.current().rung.height, 720);
    }

    #[test]
    fn drops_after_two_bad_samples_and_holds() {
        let mut c = Controller::new(caps(1080), Policy::default());
        let bad = Sample { rtt_ms: 80, loss_permille: 80, avail_out_kbps: 10_000, cpu_limited: false };
        assert!(c.on_sample(0, bad).is_none(), "một mẫu xấu chưa đủ");
        let p = c.on_sample(1000, bad).expect("mẫu xấu thứ hai → hạ");
        assert_eq!((p.rung.height, p.reason), (540, Reason::BadNetwork));
        // vừa hạ: mạng tốt trở lại cũng không được lên trong 15 s
        let ev = run(&mut c, 2000, 14, good(10_000));
        assert!(ev.is_empty(), "{ev:?}");
        // sau đó mới leo (cần thêm 10 s ổn định)
        let ev = run(&mut c, 16_000, 30, good(10_000));
        assert_eq!(ev.first().map(|(_, p)| p.rung.height), Some(720));
    }

    #[test]
    fn collapse_drops_immediately_multiple_rungs() {
        let mut c = Controller::new(caps(2160), Policy::default());
        run(&mut c, 0, 30, good(50_000));
        assert!(c.current().rung.height >= 1080);
        let p = c.on_sample(100_000, good(400)).expect("băng thông sập");
        assert_eq!(p.reason, Reason::NetworkCollapsed);
        assert_eq!(p.rung.height, 180, "400 kbps*0.85=340 ≥ 150*1.25=187 nhưng < 500*1.25=625 → bậc 180p");
    }

    #[test]
    fn cpu_limit_steps_down() {
        let mut c = Controller::new(caps(1080), Policy::default());
        let s = Sample { rtt_ms: 30, loss_permille: 0, avail_out_kbps: 20_000, cpu_limited: true };
        c.on_sample(0, s);
        let p = c.on_sample(1000, s).unwrap();
        assert_eq!(p.reason, Reason::CpuLimited);
        assert_eq!(p.rung.height, 540);
    }

    #[test]
    fn caps_change_forces_drop_to_ceiling() {
        let mut c = Controller::new(caps(1080), Policy::default());
        run(&mut c, 0, 40, good(20_000));
        assert_eq!(c.current().rung.height, 1080);
        let mut hot = caps(1080);
        hot.thermal_throttled = true;
        c.set_caps(hot);
        let p = c.on_sample(50_000, good(20_000)).unwrap();
        assert_eq!((p.rung.height, p.reason), (720, Reason::DeviceCeiling));
    }

    #[test]
    fn unknown_bandwidth_keeps_current() {
        let mut c = Controller::new(caps(1080), Policy::default());
        let before = c.current().rung_index;
        let ev = run(&mut c, 0, 60, Sample { rtt_ms: 50, loss_permille: 0, avail_out_kbps: 0, cpu_limited: false });
        assert!(ev.is_empty());
        assert_eq!(c.current().rung_index, before);
    }

    #[test]
    fn audio_bitrate_steps() {
        assert_eq!(audio_bitrate_kbps(5_000, 0, false), 64);
        assert_eq!(audio_bitrate_kbps(250, 0, false), 32);
        assert_eq!(audio_bitrate_kbps(5_000, 60, false), 32);
        assert_eq!(audio_bitrate_kbps(5_000, 0, true), 32);
        assert_eq!(audio_bitrate_kbps(90, 0, false), 24);
        assert_eq!(audio_bitrate_kbps(5_000, 150, false), 24);
        assert_eq!(audio_bitrate_kbps(0, 0, false), 64, "chưa biết băng thông: giữ 64");
    }
}
