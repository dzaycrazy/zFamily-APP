//! Cầu Kotlin ↔ zf-core. Chỉ mở ra những phần KHÔNG giữ trạng thái chung hoặc tự đóng gói trạng thái (parser SSE, backoff,
//! tách tin, kế hoạch upload). Máy trạng thái `Sync` và `Outbox` sẽ được mở ở phần sau, khi đã có vòng build thật để thử.

use std::sync::Mutex;

uniffi::setup_scaffolding!();

/// Parser luồng SSE. Kotlin tạo một cái cho mỗi lần nối và `feed` từng mảnh byte đọc được.
#[derive(uniffi::Object)]
pub struct SseParser {
    inner: Mutex<zf_core::sse::SseParser>,
}

#[uniffi::export]
impl SseParser {
    #[uniffi::constructor]
    pub fn new() -> Self {
        SseParser { inner: Mutex::new(zf_core::sse::SseParser::new()) }
    }

    /// Trả các payload `data:` đã hoàn chỉnh (mỗi phần tử là một JSON sự kiện).
    pub fn feed(&self, bytes: Vec<u8>) -> Vec<String> {
        self.inner.lock().unwrap_or_else(|e| e.into_inner()).feed(&bytes)
    }
}

/// Độ trễ (ms) trước lần nối/gửi lại thứ `attempt`.
#[uniffi::export]
pub fn backoff_delay_ms(attempt: u32, jitter_seed: u64) -> u64 {
    zf_core::backoff::delay_ms(attempt, jitter_seed)
}

/// Tách tin dài đúng như server (UTF-16, tối đa 2000 đơn vị mỗi tin).
#[uniffi::export]
pub fn split_message(text: String) -> Vec<String> {
    zf_core::split::split_text(&text, zf_core::split::CHAT_MAX_TEXT)
}

#[derive(uniffi::Record)]
pub struct UploadPart {
    pub index: u32,
    pub start: u64,
    pub length: u64,
}

#[derive(uniffi::Record)]
pub struct UploadInfo {
    pub part_size: u64,
    pub parts: Vec<UploadPart>,
}

#[derive(Debug, uniffi::Error)]
pub enum CoreError {
    BadUploadId,
    EmptyFile,
    TooBig,
}

impl std::fmt::Display for CoreError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "{self:?}")
    }
}

impl std::error::Error for CoreError {}

/// Chia tệp `total` byte thành các khối (id `u` = 16–32 ký tự hex do Kotlin sinh).
#[uniffi::export]
pub fn plan_upload(u: String, total: u64) -> Result<UploadInfo, CoreError> {
    use zf_core::upload::{UploadError, UploadPlan};
    let p = UploadPlan::new(&u, total).map_err(|e| match e {
        UploadError::BadId => CoreError::BadUploadId,
        UploadError::Empty => CoreError::EmptyFile,
        UploadError::TooBig => CoreError::TooBig,
    })?;
    let parts = (0..p.n)
        .filter_map(|i| p.range(i).map(|(start, length)| UploadPart { index: i, start, length }))
        .collect();
    Ok(UploadInfo { part_size: p.part_size, parts })
}

// ---- Chất lượng cuộc gọi (zf_core::quality) -------------------------------------------------------------------

#[derive(uniffi::Record)]
pub struct CallCaps {
    pub max_encode_height: u32,
    pub max_camera_height: u32,
    pub battery_saver: bool,
    pub thermal_throttled: bool,
    pub metered: bool,
}

#[derive(uniffi::Record)]
pub struct CallPolicy {
    pub allow_hd_on_metered: bool,
    pub user_max_height: u32,
}

#[derive(uniffi::Record)]
pub struct CallSample {
    pub rtt_ms: u32,
    pub loss_permille: u32,
    pub avail_out_kbps: u32,
    pub cpu_limited: bool,
}

#[derive(uniffi::Enum)]
pub enum CallReason {
    Start,
    DeviceCeiling,
    BadNetwork,
    NetworkCollapsed,
    CpuLimited,
    Recovered,
}

#[derive(uniffi::Record)]
pub struct CallPlan {
    pub rung_index: u32,
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub max_bitrate_kbps: u32,
    pub reason: CallReason,
}

fn to_plan(p: zf_core::quality::Plan) -> CallPlan {
    use zf_core::quality::Reason as R;
    CallPlan {
        rung_index: p.rung_index as u32,
        width: p.rung.width,
        height: p.rung.height,
        fps: p.rung.fps,
        max_bitrate_kbps: p.rung.max_bitrate_kbps,
        reason: match p.reason {
            R::Start => CallReason::Start,
            R::DeviceCeiling => CallReason::DeviceCeiling,
            R::BadNetwork => CallReason::BadNetwork,
            R::NetworkCollapsed => CallReason::NetworkCollapsed,
            R::CpuLimited => CallReason::CpuLimited,
            R::Recovered => CallReason::Recovered,
        },
    }
}

fn to_caps(c: CallCaps) -> zf_core::quality::Caps {
    zf_core::quality::Caps {
        max_encode_height: c.max_encode_height,
        max_camera_height: c.max_camera_height,
        battery_saver: c.battery_saver,
        thermal_throttled: c.thermal_throttled,
        metered: c.metered,
    }
}

/// Bộ chọn chất lượng cho MỘT cuộc gọi video. Kotlin gọi `on_sample` mỗi ~1 giây với số liệu `getStats`.
#[derive(uniffi::Object)]
pub struct QualityController {
    inner: Mutex<zf_core::quality::Controller>,
}

#[uniffi::export]
impl QualityController {
    #[uniffi::constructor]
    pub fn new(caps: CallCaps, policy: CallPolicy) -> Self {
        let p = zf_core::quality::Policy { allow_hd_on_metered: policy.allow_hd_on_metered, user_max_height: policy.user_max_height };
        QualityController { inner: Mutex::new(zf_core::quality::Controller::new(to_caps(caps), p)) }
    }

    pub fn current(&self) -> CallPlan {
        to_plan(self.inner.lock().unwrap_or_else(|e| e.into_inner()).current())
    }

    pub fn set_caps(&self, caps: CallCaps) {
        self.inner.lock().unwrap_or_else(|e| e.into_inner()).set_caps(to_caps(caps));
    }

    /// `Some(plan)` khi cần đổi bậc.
    pub fn on_sample(&self, now_ms: i64, s: CallSample) -> Option<CallPlan> {
        let s = zf_core::quality::Sample { rtt_ms: s.rtt_ms, loss_permille: s.loss_permille, avail_out_kbps: s.avail_out_kbps, cpu_limited: s.cpu_limited };
        self.inner.lock().unwrap_or_else(|e| e.into_inner()).on_sample(now_ms, s).map(to_plan)
    }
}

#[uniffi::export]
pub fn audio_bitrate_kbps(avail_out_kbps: u32, loss_permille: u32, metered: bool) -> u32 {
    zf_core::quality::audio_bitrate_kbps(avail_out_kbps, loss_permille, metered)
}
