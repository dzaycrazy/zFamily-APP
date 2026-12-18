//! Hàng đợi gửi tin. Mỗi tin có `client_id` do Kotlin sinh MỘT LẦN và giữ nguyên khi thử lại; server dùng nó để không tạo
//! tin trùng (API.md mục 4). Lõi chỉ quyết định "gửi tin nào, khi nào, thất bại kiểu gì"; việc gọi mạng do Kotlin làm.
//!
//! Luật:
//! - Trong cùng một đoạn, tin gửi theo thứ tự tạo. Tin trước lỗi TẠM (mất mạng, 5xx, 429) thì tin sau chờ.
//! - Lỗi VĨNH VIỄN (400, 403, 404, 413) đánh dấu Failed, KHÔNG chặn tin sau; người dùng bấm gửi lại hoặc xoá.
//! - 401 (hết phiên): dừng toàn bộ hàng đợi tới khi đăng nhập lại (`resume_after_login`), không tính là lần thử.
//! - Thử lại lùi dần (`backoff`), không giới hạn số lần cho lỗi tạm (tin chưa gửi được thì cứ nằm đó, như Telegram).

use crate::backoff::delay_ms;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Attachment {
    /// "img" | "video" | "file"
    pub kind: String,
    /// id do upload-finish trả về
    pub id: String,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum State {
    Queued,
    Sending,
    /// lỗi vĩnh viễn, chờ người dùng quyết định
    Failed,
    Sent,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct OutMsg {
    pub client_id: String,
    pub conversation_id: String,
    pub text: String,
    pub attachments: Vec<Attachment>,
    pub reply_to: Option<String>,
    pub created: i64,
    pub state: State,
    pub attempts: u32,
    pub next_try: i64,
    pub last_error: Option<String>,
    /// id tin đầu tiên server trả về khi gửi xong
    pub server_id: Option<String>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum SendResult {
    /// 200 {ok:true} (kể cả duplicate:true)
    Ok { server_id: String },
    /// không tới được server / đứt giữa chừng / timeout
    Network,
    Http { code: u16, message: String },
}

#[derive(Debug, PartialEq, Eq)]
pub enum EnqueueError {
    BadClientId,
    Duplicate,
    Empty,
}

fn valid_client_id(s: &str) -> bool {
    (8..=40).contains(&s.len()) && s.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
}

#[derive(Default, Clone, Debug)]
pub struct Outbox {
    items: Vec<OutMsg>,
    auth_required: bool,
}

impl Outbox {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn items(&self) -> &[OutMsg] {
        &self.items
    }

    pub fn auth_required(&self) -> bool {
        self.auth_required
    }

    pub fn get(&self, client_id: &str) -> Option<&OutMsg> {
        self.items.iter().find(|m| m.client_id == client_id)
    }

    pub fn pending_count(&self) -> usize {
        self.items.iter().filter(|m| matches!(m.state, State::Queued | State::Sending)).count()
    }

    /// Tin chờ gửi của một đoạn (để giao diện vẽ bong bóng "đang gửi" dưới tin thật).
    pub fn for_conversation<'a>(&'a self, cid: &'a str) -> impl Iterator<Item = &'a OutMsg> + 'a {
        self.items.iter().filter(move |m| m.conversation_id == cid && m.state != State::Sent)
    }

    pub fn enqueue(
        &mut self,
        client_id: &str,
        conversation_id: &str,
        text: &str,
        attachments: Vec<Attachment>,
        reply_to: Option<String>,
        now: i64,
    ) -> Result<(), EnqueueError> {
        if !valid_client_id(client_id) {
            return Err(EnqueueError::BadClientId);
        }
        if self.get(client_id).is_some() {
            return Err(EnqueueError::Duplicate);
        }
        if text.is_empty() && attachments.is_empty() {
            return Err(EnqueueError::Empty);
        }
        self.items.push(OutMsg {
            client_id: client_id.into(),
            conversation_id: conversation_id.into(),
            text: text.into(),
            attachments,
            reply_to,
            created: now,
            state: State::Queued,
            attempts: 0,
            next_try: now,
            last_error: None,
            server_id: None,
        });
        Ok(())
    }

    /// Tin nên gửi ngay bây giờ (nếu có). Không đổi trạng thái; gọi `mark_sending` khi bắt đầu gửi.
    pub fn next_due(&self, now: i64) -> Option<&OutMsg> {
        if self.auth_required {
            return None;
        }
        self.items.iter().find(|m| {
            m.state == State::Queued
                && m.next_try <= now
                && !self.blocked_by_earlier(m)
        })
    }

    /// Tin trước đó CÙNG đoạn còn đang chờ/đang gửi (lỗi tạm) → tin này phải chờ để giữ thứ tự.
    fn blocked_by_earlier(&self, m: &OutMsg) -> bool {
        self.items.iter().take_while(|x| x.client_id != m.client_id).any(|x| {
            x.conversation_id == m.conversation_id && matches!(x.state, State::Queued | State::Sending)
        })
    }

    /// Khi nào nên đánh thức lại để thử (ms epoch). None nếu không có gì chờ.
    pub fn next_wakeup(&self, now: i64) -> Option<i64> {
        if self.auth_required {
            return None;
        }
        self.items
            .iter()
            .filter(|m| m.state == State::Queued)
            .map(|m| m.next_try.max(now))
            .min()
    }

    pub fn mark_sending(&mut self, client_id: &str) -> bool {
        match self.items.iter_mut().find(|m| m.client_id == client_id && m.state == State::Queued) {
            Some(m) => {
                m.state = State::Sending;
                true
            }
            None => false,
        }
    }

    /// Kết quả một lần gửi. `jitter_seed` cho backoff.
    pub fn on_result(&mut self, client_id: &str, res: SendResult, now: i64, jitter_seed: u64) {
        let Some(m) = self.items.iter_mut().find(|m| m.client_id == client_id) else { return };
        if m.state == State::Sent {
            return;
        }
        match res {
            SendResult::Ok { server_id } => {
                m.state = State::Sent;
                m.server_id = Some(server_id);
                m.last_error = None;
            }
            SendResult::Http { code: 401, .. } => {
                m.state = State::Queued;
                m.next_try = now;
                self.auth_required = true;
            }
            SendResult::Http { code, message } if matches!(code, 400 | 403 | 404 | 413 | 422) => {
                m.state = State::Failed;
                m.attempts += 1;
                m.last_error = Some(message);
            }
            SendResult::Http { code, message } => {
                // 408, 409, 429, 5xx và mã lạ: coi là tạm thời
                m.state = State::Queued;
                m.last_error = Some(format!("{code} {message}"));
                m.next_try = now + delay_ms(m.attempts, jitter_seed) as i64;
                m.attempts += 1;
            }
            SendResult::Network => {
                m.state = State::Queued;
                m.last_error = Some("network".into());
                m.next_try = now + delay_ms(m.attempts, jitter_seed) as i64;
                m.attempts += 1;
            }
        }
    }

    /// Đăng nhập lại xong: mở hàng đợi, thử ngay.
    pub fn resume_after_login(&mut self, now: i64) {
        self.auth_required = false;
        for m in self.items.iter_mut().filter(|m| m.state == State::Queued) {
            m.next_try = now;
        }
    }

    /// Mạng vừa có lại: bỏ qua phần chờ backoff.
    pub fn network_restored(&mut self, now: i64) {
        for m in self.items.iter_mut().filter(|m| m.state == State::Queued) {
            m.next_try = now;
        }
    }

    /// Người dùng bấm "gửi lại" tin lỗi vĩnh viễn (giữ nguyên client_id).
    pub fn retry(&mut self, client_id: &str, now: i64) -> bool {
        match self.items.iter_mut().find(|m| m.client_id == client_id && m.state == State::Failed) {
            Some(m) => {
                m.state = State::Queued;
                m.next_try = now;
                m.last_error = None;
                true
            }
            None => false,
        }
    }

    /// Xoá (huỷ tin chưa gửi hoặc dọn tin đã gửi). Tin đang `Sending` không huỷ được.
    pub fn remove(&mut self, client_id: &str) -> bool {
        let n = self.items.len();
        self.items.retain(|m| !(m.client_id == client_id && m.state != State::Sending));
        self.items.len() != n
    }

    /// Dọn tin đã gửi xong từ lâu (giữ lại một chút để giao diện khớp tin thật với tin tạm).
    pub fn prune_sent(&mut self, older_than: i64) -> usize {
        let n = self.items.len();
        self.items.retain(|m| !(m.state == State::Sent && m.created < older_than));
        n - self.items.len()
    }

    /// Khởi động lại app: tin đang `Sending` lúc app chết có thể đã tới server hoặc chưa → đưa về Queued.
    /// An toàn vì thử lại dùng cùng `client_id` (server chống trùng).
    pub fn recover_after_restart(&mut self, now: i64) {
        for m in self.items.iter_mut().filter(|m| m.state == State::Sending) {
            m.state = State::Queued;
            m.next_try = now;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const A: &str = "aaaaaaaa1";
    const B: &str = "bbbbbbbb2";
    const C: &str = "cccccccc3";

    fn ob() -> Outbox {
        let mut o = Outbox::new();
        o.enqueue(A, "c1", "một", vec![], None, 100).unwrap();
        o.enqueue(B, "c1", "hai", vec![], None, 101).unwrap();
        o.enqueue(C, "c2", "ba", vec![], None, 102).unwrap();
        o
    }
    fn ok(id: &str) -> SendResult {
        SendResult::Ok { server_id: id.into() }
    }

    #[test]
    fn validation() {
        let mut o = Outbox::new();
        assert_eq!(o.enqueue("short", "c", "x", vec![], None, 0), Err(EnqueueError::BadClientId));
        assert_eq!(o.enqueue("bad id!!!!!", "c", "x", vec![], None, 0), Err(EnqueueError::BadClientId));
        assert_eq!(o.enqueue(A, "c", "", vec![], None, 0), Err(EnqueueError::Empty));
        o.enqueue(A, "c", "x", vec![], None, 0).unwrap();
        assert_eq!(o.enqueue(A, "c", "y", vec![], None, 0), Err(EnqueueError::Duplicate));
        // chỉ tệp, không chữ: hợp lệ
        o.enqueue(B, "c", "", vec![Attachment { kind: "file".into(), id: "f1".into() }], None, 0).unwrap();
    }

    #[test]
    fn fifo_per_conversation_but_parallel_across() {
        let mut o = ob();
        assert_eq!(o.next_due(200).unwrap().client_id, A);
        o.mark_sending(A);
        // c1: B bị A chặn; c2: C được gửi
        assert_eq!(o.next_due(200).unwrap().client_id, C);
        o.mark_sending(C);
        assert!(o.next_due(200).is_none());
        o.on_result(A, ok("s1"), 210, 1);
        assert_eq!(o.next_due(210).unwrap().client_id, B);
    }

    #[test]
    fn network_error_backs_off_and_blocks_followers() {
        let mut o = ob();
        o.mark_sending(A);
        o.on_result(A, SendResult::Network, 1000, 7);
        let a = o.get(A).unwrap();
        assert_eq!((a.state, a.attempts), (State::Queued, 1));
        assert!(a.next_try > 1000 && a.next_try <= 1000 + 1200);
        // B (cùng đoạn) vẫn phải chờ A dù tới giờ
        assert_ne!(o.next_due(1000 + 5000).map(|m| m.client_id.clone()), Some(B.to_string()));
        assert_eq!(o.next_due(a.next_try).unwrap().client_id, A);
        // lùi dần
        o.mark_sending(A);
        o.on_result(A, SendResult::Network, 5000, 7);
        assert!(o.get(A).unwrap().next_try - 5000 >= 1500, "lần 2 phải chờ lâu hơn lần 1");
    }

    #[test]
    fn permanent_failure_does_not_block_followers() {
        let mut o = ob();
        o.mark_sending(A);
        o.on_result(A, SendResult::Http { code: 403, message: "Không thể gửi tin nhắn cho người này".into() }, 300, 1);
        assert_eq!(o.get(A).unwrap().state, State::Failed);
        assert_eq!(o.get(A).unwrap().last_error.as_deref(), Some("Không thể gửi tin nhắn cho người này"));
        assert_eq!(o.next_due(300).unwrap().client_id, B);
        // bấm gửi lại: giữ nguyên client_id
        assert!(o.retry(A, 400));
        assert_eq!(o.get(A).unwrap().state, State::Queued);
        assert!(!o.retry(B, 400));
    }

    #[test]
    fn unauthorized_pauses_everything_until_login() {
        let mut o = ob();
        o.mark_sending(A);
        o.on_result(A, SendResult::Http { code: 401, message: "Chưa đăng nhập".into() }, 500, 1);
        assert!(o.auth_required());
        assert_eq!(o.get(A).unwrap().attempts, 0, "401 không tính là lần thử");
        assert!(o.next_due(10_000).is_none());
        assert!(o.next_wakeup(10_000).is_none());
        o.resume_after_login(20_000);
        assert!(!o.auth_required());
        assert_eq!(o.next_due(20_000).unwrap().client_id, A);
    }

    #[test]
    fn server_errors_are_transient() {
        for code in [408u16, 409, 429, 500, 502, 524] {
            let mut o = ob();
            o.mark_sending(A);
            o.on_result(A, SendResult::Http { code, message: "x".into() }, 0, 3);
            assert_eq!(o.get(A).unwrap().state, State::Queued, "{code}");
        }
        for code in [400u16, 403, 404, 413] {
            let mut o = ob();
            o.mark_sending(A);
            o.on_result(A, SendResult::Http { code, message: "x".into() }, 0, 3);
            assert_eq!(o.get(A).unwrap().state, State::Failed, "{code}");
        }
    }

    #[test]
    fn restart_recovers_sending_and_duplicate_reply_is_success() {
        let mut o = ob();
        o.mark_sending(A);
        o.recover_after_restart(900);
        assert_eq!(o.get(A).unwrap().state, State::Queued);
        // gửi lại → server trả duplicate:true (vẫn là Ok với cùng server_id)
        o.mark_sending(A);
        o.on_result(A, ok("s1"), 910, 1);
        assert_eq!(o.get(A).unwrap().server_id.as_deref(), Some("s1"));
        // kết quả muộn/lặp không đảo ngược trạng thái
        o.on_result(A, SendResult::Network, 920, 1);
        assert_eq!(o.get(A).unwrap().state, State::Sent);
    }

    #[test]
    fn remove_and_prune_and_listing() {
        let mut o = ob();
        o.mark_sending(A);
        assert!(!o.remove(A), "đang gửi thì không huỷ");
        assert!(o.remove(B));
        assert_eq!(o.for_conversation("c1").count(), 1);
        o.on_result(A, ok("s1"), 10, 1);
        assert_eq!(o.for_conversation("c1").count(), 0, "đã gửi không còn là tin tạm");
        assert_eq!(o.prune_sent(1000), 1);
        assert_eq!(o.pending_count(), 1);
    }

    #[test]
    fn network_restored_skips_backoff() {
        let mut o = ob();
        o.mark_sending(A);
        o.on_result(A, SendResult::Network, 0, 1);
        assert!(o.next_due(10).is_none());
        o.network_restored(10);
        assert_eq!(o.next_due(10).unwrap().client_id, A);
        assert_eq!(o.next_wakeup(5), Some(10));
    }
}
