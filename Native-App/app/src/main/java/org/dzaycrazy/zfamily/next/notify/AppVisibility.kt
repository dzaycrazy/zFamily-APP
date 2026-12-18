package org.dzaycrazy.zfamily.next.notify

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/** App có đang hiện trên màn hình không (ProcessLifecycleOwner: STARTED = có Activity nhìn thấy). */
object AppVisibility {
    @Volatile var foreground: Boolean = false
        private set

    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { foreground = true }
            override fun onStop(owner: LifecycleOwner) { foreground = false }
        })
    }
}
