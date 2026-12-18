package org.dzaycrazy.zfamily.next.domain.repo

import org.dzaycrazy.zfamily.next.domain.model.Attachment

/** Tải một tệp đính kèm về máy để mở bằng app khác. Trả Uri dạng chuỗi (content://) đã cấp quyền đọc. Ném HttpError/NetworkError. */
interface FileFetcher {
    suspend fun fetch(a: Attachment): String
}
