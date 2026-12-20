package org.dzaycrazy.zfamily.next.ui.sample

/** Dữ liệu mẫu cho các màn UI tĩnh. Chưa nối server; thay bằng ViewModel ở giai đoạn logic. */

data class SamplePerson(val user: String, val name: String, val online: Boolean = false, val note: String = "")

data class SampleConv(val name: String, val last: String, val time: String, val unread: Int = 0)

data class SampleStoryItem(val caption: String, val kind: String, val time: String)

data class SampleStory(val name: String, val seen: Boolean = false, val mine: Boolean = false, val items: List<SampleStoryItem> = emptyList())

data class SampleViewer(val name: String, val time: String, val reaction: String = "")

/** type theo web (`notify-center.js`): fdReact, fdComment, fdShare, fdPost, stReact, friend, chatLoc, mention, quest. day: 0 hôm nay, 1 hôm qua, 2 trước đó. */
data class SampleNotice(
    val id: Int,
    val type: String,
    val actors: List<String>,
    val ago: String,
    val day: Int,
    val read: Boolean = false,
    val sub: String = "",
    val label: String = "",
    val text: String = "",
    val where: String = "",
)

data class SamplePost(
    val author: String,
    val time: String,
    val audience: String,
    val text: String,
    val media: String = "",
    val reactions: Int = 0,
    val comments: Int = 0,
    val shares: Int = 0,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val day: String = "Hôm nay",
)

data class SampleCall(val title: String, val members: Int, val host: String)

data class SampleComment(val author: String, val ago: String, val text: String, val likes: Int = 0, val replies: List<SampleComment> = emptyList())

/** [kind] là chỉ số trong [Sample.reactionNames] (0 Thích … 6 Phẫn nộ). */
data class SampleReactor(val name: String, val kind: Int)

data class SampleSong(val title: String, val artist: String, val length: String)

object Sample {
    val me = SamplePerson("minh.an", "Minh An", online = true)

    val people = listOf(
        SamplePerson("lan.pham", "Lan Phạm", online = true),
        SamplePerson("khoa_tran", "Khoa Trần", online = true),
        SamplePerson("thu.ha", "Thu Hà", online = true),
        SamplePerson("bao.le", "Bảo Lê", online = true),
        SamplePerson("my.vo", "Mỹ Võ"),
        SamplePerson("duc.nguyen", "Đức Nguyễn"),
    )

    val requests = listOf(
        SamplePerson("hoang.long", "Hoàng Long", note = "3 bạn chung"),
        SamplePerson("ngoc.anh", "Ngọc Anh", note = "1 bạn chung"),
    )

    val calls = listOf(SampleCall("Nhóm Gia đình", members = 3, host = "Lan Phạm"))

    val convs = listOf(
        SampleConv("Lan Phạm", "Tối nay mấy giờ vậy?", "21:04", unread = 2),
        SampleConv("Nhóm Gia đình", "Khoa: mai mình đi sớm nhé", "20:31", unread = 5),
        SampleConv("Khoa Trần", "Đã gửi một ảnh", "Hôm qua"),
        SampleConv("Thu Hà", "Ok, cảm ơn nhé", "Thứ Hai"),
    )

    val stories = listOf(
        SampleStory("Tin của bạn", mine = true, items = listOf(
            SampleStoryItem("Sáng nay ở quán quen", "Ảnh", "2 giờ"),
            SampleStoryItem("", "Video", "35 phút"),
        )),
        SampleStory("Lan Phạm", items = listOf(
            SampleStoryItem("Chiều nay trời đẹp", "Ảnh", "20 phút"),
            SampleStoryItem("Đi dạo quanh hồ", "Video", "18 phút"),
            SampleStoryItem("", "Ảnh", "5 phút"),
        )),
        SampleStory("Khoa Trần", items = listOf(SampleStoryItem("Bản dựng đầu tiên", "Ảnh", "2 giờ"))),
        SampleStory("Thu Hà", seen = true, items = listOf(SampleStoryItem("Cà phê cuối tuần?", "Ảnh", "5 giờ"))),
        SampleStory("Bảo Lê", seen = true, items = listOf(SampleStoryItem("", "Ảnh", "9 giờ"))),
    )

    val viewers = listOf(
        SampleViewer("Lan Phạm", "12 phút", reaction = "Tim"),
        SampleViewer("Khoa Trần", "40 phút"),
        SampleViewer("Thu Hà", "1 giờ", reaction = "Cười"),
        SampleViewer("Bảo Lê", "1 giờ"),
    )

    val strangers = listOf(SamplePerson("quang.huy", "Quang Huy"), SamplePerson("thao.nguyen", "Thảo Nguyễn"))

    val outgoing = listOf(SamplePerson("tuan.kiet", "Tuấn Kiệt", note = "Đang chờ"))

    val mutedStories = listOf(SamplePerson("duc.nguyen", "Đức Nguyễn"), SamplePerson("my.vo", "Mỹ Võ"))

    val notices = listOf(
        SampleNotice(1, "fdReact", listOf("Lan Phạm", "Khoa Trần", "Thu Hà"), "5 phút trước", 0, label = "Tim"),
        SampleNotice(2, "fdComment", listOf("Khoa Trần"), "32 phút trước", 0, text = "Đẹp quá, đi chung lần sau nhé"),
        SampleNotice(3, "friend", listOf("Hoàng Long"), "2 giờ trước", 0, sub = "req"),
        SampleNotice(4, "mention", listOf("Thu Hà"), "Hôm qua", 1, read = true, where = "Nhóm Gia đình", text = "Ai nhận chở mẹ ra sân bay thì báo giúp mình"),
        SampleNotice(5, "stReact", listOf("Bảo Lê"), "Hôm qua", 1, read = true, label = "Buồn"),
        SampleNotice(6, "friend", listOf("Ngọc Anh"), "3 ngày trước", 2, read = true, sub = "accept"),
        SampleNotice(7, "fdShare", listOf("Mỹ Võ"), "4 ngày trước", 2, read = true),
        SampleNotice(8, "quest", emptyList(), "5 ngày trước", 2, read = true, label = "Người bạn đồng hành"),
    )

    val posts = listOf(
        SamplePost("Lan Phạm", "20 phút trước", "Bạn bè", "Chiều nay trời đẹp, đi dạo một vòng quanh hồ.", media = "Ảnh", reactions = 12, comments = 3, shares = 1, liked = true),
        SamplePost("Khoa Trần", "2 giờ trước", "Công khai", "Vừa xong bản dựng đầu tiên cho dự án mới. Ai rảnh góp ý giúp mình.", reactions = 5, comments = 8),
        SamplePost("Thu Hà", "Hôm qua, 19:40", "Bạn bè", "Cuối tuần này có ai đi cà phê không?", reactions = 7, comments = 14, saved = true, day = "Hôm qua"),
        SamplePost("Bảo Lê", "Hôm qua, 08:10", "Chỉ mình tôi", "Ghi chú: gia hạn tên miền trước ngày 30.", day = "Hôm qua"),
    )

    /** Thứ tự và tên theo web (`feed.rx.0`…`feed.rx.6`). */
    val reactionNames = listOf("Thích", "Yêu thích", "Thương thương", "Haha", "Wow", "Buồn", "Phẫn nộ")

    val reactors = listOf(
        SampleReactor("Lan Phạm", 0), SampleReactor("Khoa Trần", 1), SampleReactor("Thu Hà", 3),
        SampleReactor("Bảo Lê", 0), SampleReactor("Mỹ Võ", 4), SampleReactor("Đức Nguyễn", 2),
    )

    val comments = listOf(
        SampleComment(
            "Khoa Trần", "32 phút", "Đẹp quá, đi chung lần sau nhé", likes = 3,
            replies = listOf(SampleComment("Lan Phạm", "20 phút", "Được, cuối tuần này nhé", likes = 1)),
        ),
        SampleComment("Thu Hà", "1 giờ", "Chỗ này ở đâu vậy?"),
        SampleComment("Bảo Lê", "2 giờ", "Ảnh đẹp, màu lên rất ổn", likes = 2),
    )

    val songs = listOf(
        SampleSong("Một Ngày Bình Yên", "Nhóm Gió", "3:42"),
        SampleSong("Chiều Cuối Tuần", "Mai Anh", "4:05"),
        SampleSong("Về Nhà", "Hải Đăng", "3:18"),
        SampleSong("Đường Dài", "Phong Vũ", "4:31"),
    )

    val statusEmojis = listOf(
        "\uD83D\uDE0A", "\uD83D\uDE0E", "\uD83D\uDE34", "\uD83C\uDFAE", "\uD83C\uDFA7", "\uD83D\uDCDA",
        "\u2615", "\uD83C\uDF55", "\uD83D\uDCBB", "\uD83C\uDFC3", "\u2708\uFE0F", "\uD83C\uDF27\uFE0F",
    )

    val recentSearches = listOf("lan phạm", "đi dạo", "khoa", "cà phê cuối tuần")

    fun suggestions(q: String): List<String> {
        val k = q.trim().lowercase()
        if (k.isEmpty()) return emptyList()
        return listOf(k, "$k gần đây", "$k bạn bè", "bài viết $k")
    }
}
