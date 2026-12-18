package org.dzaycrazy.zfamily.next.notify

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import dagger.hilt.android.qualifiers.ApplicationContext
import org.dzaycrazy.zfamily.next.MainActivity
import org.dzaycrazy.zfamily.next.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cuộc gọi đến: thông báo toàn màn hình (hiện cả khi khoá màn hình) + chuông + rung, dừng khi nghe / từ chối / kết thúc.
 *  - Chuông: nhạc chuông mặc định của máy, phát lặp ở luồng chuông (MediaPlayer, USAGE_NOTIFICATION_RINGTONE).
 *  - Tôn trọng chế độ chuông: Bình thường = chuông + rung; Rung = chỉ rung; Im lặng = không gì cả (vẫn hiện thông báo).
 *  - Tôn trọng Không làm phiền: chỉ đổ chuông khi bộ lọc là "cho tất cả". Chế độ "chỉ ưu tiên" cũng im, vì app không biết
 *    người gọi có nằm trong danh sách ưu tiên hay không (làm đúng cần Telecom `ConnectionService`, chưa làm).
 *  - Quá 60 giây tự dừng (server cũng tự kết thúc cuộc gọi không ai nghe).
 */
@Singleton
class CallAlert @Inject constructor(@ApplicationContext private val ctx: Context) {
    private var player: MediaPlayer? = null
    private val nm get() = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val vibrator: Vibrator get() =
        if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    @Synchronized
    fun start(callId: String, peer: String, video: Boolean) {
        postNotification(peer, video)
        ring()
    }

    @Synchronized
    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator.cancel() }
        NotificationManagerCompat.from(ctx).cancel(Actions.ID_CALL_INCOMING)
    }

    /** Cuộc gọi nhỡ: một thông báo thường ở kênh tin nhắn, bấm vào mở app. */
    fun missed(peer: String, video: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            ctx, 23, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, Actions.CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setContentTitle(peer)
            .setContentText(if (video) "Cuộc gọi video nhỡ" else "Cuộc gọi nhỡ")
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(Actions.ID_MESSAGE_BASE - 1 - (peer.hashCode() and 0xFF), n) }
    }

    private fun postNotification(peer: String, video: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        fun activity(action: String, req: Int) = PendingIntent.getActivity(
            ctx, req,
            Intent(ctx, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val decline = PendingIntent.getBroadcast(
            ctx, 20, Intent(ctx, CallActionReceiver::class.java).setAction(Actions.DECLINE_CALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val caller = Person.Builder().setName(peer).setImportant(true).build()
        val n = NotificationCompat.Builder(ctx, Actions.CH_CALLS)
            .setSmallIcon(R.drawable.ic_stat_zf)
            .setContentTitle(peer)
            .setContentText(if (video) "Cuộc gọi video đến" else "Cuộc gọi đến")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(60_000)
            .setFullScreenIntent(activity(Actions.SHOW_CALL, 21), true)
            .setContentIntent(activity(Actions.SHOW_CALL, 21))
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, decline, activity(Actions.ANSWER_CALL, 22)))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(Actions.ID_CALL_INCOMING, n) }
    }

    private fun ring() {
        val filter = nm.currentInterruptionFilter
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return
        val mode = audio.ringerMode
        if (mode == AudioManager.RINGER_MODE_SILENT) return
        runCatching { vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 0)) }
        if (mode != AudioManager.RINGER_MODE_NORMAL) return
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                setDataSource(ctx, uri)
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
    }
}
