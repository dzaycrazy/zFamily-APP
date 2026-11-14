package org.dzaycrazy.zfamily;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.util.HashMap;
import java.util.Map;

/** Phát video (chat / bảng tin / story) toàn màn hình — VideoView + MediaController, tải HTTPS có Cookie phiên. */
public class VideoActivity extends Activity {
    private VideoView vv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String url = getIntent().getStringExtra("url");
        String cookie = getIntent().getStringExtra("cookie");
        if (url == null || !url.startsWith("https://")) { finish(); return; }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        vv = new VideoView(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        root.addView(vv, lp);
        final ProgressBar pb = new ProgressBar(this);
        root.addView(pb, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        final TextView err = new TextView(this);
        err.setTextColor(Color.WHITE);
        err.setTextSize(15);
        err.setGravity(Gravity.CENTER);
        err.setVisibility(View.GONE);
        root.addView(err, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        setContentView(root);

        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        Map<String, String> headers = new HashMap<>();
        if (cookie != null && !cookie.isEmpty()) headers.put("Cookie", cookie);
        vv.setVideoURI(Uri.parse(url), headers);
        vv.setOnPreparedListener(mp -> { pb.setVisibility(View.GONE); mp.start(); });
        vv.setOnErrorListener((mp, what, extra) -> {
            pb.setVisibility(View.GONE);
            err.setText("Không phát được video\n(chạm để đóng)");
            err.setVisibility(View.VISIBLE);
            root.setOnClickListener(v -> finish());
            return true;
        });
        vv.setOnCompletionListener(mp -> finish());
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (vv != null) vv.pause();
    }
    }
