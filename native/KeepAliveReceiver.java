package org.dzaycrazy.zfamily;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Báo thức 5 phút của BgKeepAlive nổ → đóng app (nếu tiến trình đã chết thì BgKeepAlive.active = false nên không làm gì). */
public class KeepAliveReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && BgKeepAlive.ACTION_EXPIRE.equals(intent.getAction())) {
            BgKeepAlive.expire(context.getApplicationContext(), false);
        }
    }
}
