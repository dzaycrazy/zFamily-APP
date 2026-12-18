package org.dzaycrazy.zfamily.next.domain.repo

import org.dzaycrazy.zfamily.next.domain.model.Msg

/** Cổng ra thông báo hệ thống. Bản thật ở `notify/AndroidNotifier`. */
interface Notifier {
    /** Tin mới của người khác. `title` là tên đoạn chat; `group` = đoạn nhóm (hiện tên người gửi). */
    fun message(msg: Msg, title: String, group: Boolean)
    /** Thông báo thường (cảm xúc, kết bạn, bài viết, thông báo thử). Cùng `tag` thì thay thông báo cũ; `cid` có thì bấm vào mở đoạn chat đó. */
    fun note(tag: String, title: String, body: String, cid: String?)
    /** Đã đọc đoạn này (ở app hoặc máy khác): gỡ thông báo và lịch sử dòng của nó. */
    fun clearConversation(cid: String)
    fun clearAll()
}
