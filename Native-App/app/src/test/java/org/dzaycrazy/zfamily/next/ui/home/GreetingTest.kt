package org.dzaycrazy.zfamily.next.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test fun hourBoundariesMatchTheWeb() {
        assertEquals("Khuya rồi, An", Greeting.title(0, "An"))
        assertEquals("Khuya rồi, An", Greeting.title(4, "An"))
        assertEquals("Chào buổi sáng, An", Greeting.title(5, "An"))
        assertEquals("Chào buổi sáng, An", Greeting.title(10, "An"))
        assertEquals("Chào buổi trưa, An", Greeting.title(11, "An"))
        assertEquals("Chào buổi trưa, An", Greeting.title(13, "An"))
        assertEquals("Chào buổi chiều, An", Greeting.title(14, "An"))
        assertEquals("Chào buổi chiều, An", Greeting.title(17, "An"))
        assertEquals("Chào buổi tối, An", Greeting.title(18, "An"))
        assertEquals("Chào buổi tối, An", Greeting.title(21, "An"))
        assertEquals("Khuya rồi, An", Greeting.title(22, "An"))
        assertEquals("Khuya rồi, An", Greeting.title(23, "An"))
    }

    @Test fun summaryJoinsUnreadAndOnline() {
        assertEquals("3 tin chưa đọc", Greeting.summary(3, 0))
        assertEquals("2 bạn đang online", Greeting.summary(0, 2))
        assertEquals("3 tin chưa đọc · 2 bạn đang online", Greeting.summary(3, 2))
        assertEquals("99+ tin chưa đọc", Greeting.summary(100, 0))
        assertEquals("99 tin chưa đọc", Greeting.summary(99, 0))
        assertEquals("Chưa có tin nhắn mới", Greeting.summary(0, 0))
    }
}
