package dev.codex.padremote;

import android.app.Activity;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A local media session with a visible clock for checking the remote's media actions. */
public final class MediaTestActivity extends Activity {
    private MediaSession session;
    private TextView current;
    private long position = 30000;
    private long lastUpdate;
    private boolean playing;
    private int episode = 2;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        setContentView(scroll);
        current = new TextView(this);
        current.setTextSize(24);
        current.setGravity(Gravity.CENTER);
        body.addView(current, -1, 300);
        for (int i = 1; i <= 15; i++) {
            TextView row = new TextView(this);
            row.setText("滑动与指针测试 · 第 " + i + " 行");
            row.setTextSize(20);
            row.setGravity(Gravity.CENTER);
            row.setOnClickListener(view -> row.setText("指针点击已收到"));
            body.addView(row, -1, 210);
        }
        session = new MediaSession(this, "PadRemoteMediaTest");
        session.setMetadata(new MediaMetadata.Builder().putLong(MediaMetadata.METADATA_KEY_DURATION, 120000).build());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { position = actualPosition(); playing = true; update("play"); }
            @Override public void onPause() { position = actualPosition(); playing = false; update("pause"); }
            @Override public void onSeekTo(long time) { position = time; update("seek"); }
            @Override public void onSkipToNext() { episode++; position = 0; update("next"); }
            @Override public void onSkipToPrevious() { episode = Math.max(1, episode - 1); position = 0; update("previous"); }
            @Override @SuppressWarnings("deprecation")
            public boolean onMediaButtonEvent(android.content.Intent intent) {
                android.view.KeyEvent event = android.os.Build.VERSION.SDK_INT >= 33
                        ? intent.getParcelableExtra(android.content.Intent.EXTRA_KEY_EVENT, android.view.KeyEvent.class)
                        : intent.getParcelableExtra(android.content.Intent.EXTRA_KEY_EVENT);
                if (event == null || event.getAction() != android.view.KeyEvent.ACTION_DOWN) {
                    return super.onMediaButtonEvent(intent);
                }
                switch (event.getKeyCode()) {
                    case android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                        onSeekTo(Math.min(120000, actualPosition() + 10000)); return true;
                    case android.view.KeyEvent.KEYCODE_MEDIA_REWIND:
                        onSeekTo(Math.max(0, actualPosition() - 10000)); return true;
                    default: return super.onMediaButtonEvent(intent);
                }
            }
        });
        update("ready");
    }

    @Override protected void onResume() {
        super.onResume();
        session.setActive(true);
    }

    @Override protected void onPause() {
        super.onPause();
        session.setActive(false);
    }

    private long actualPosition() {
        return playing ? Math.min(120000, position + SystemClock.elapsedRealtime() - lastUpdate) : position;
    }

    private void update(String action) {
        lastUpdate = SystemClock.elapsedRealtime();
        int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(state, position, playing ? 1f : 0f, lastUpdate).build());
        current.setText("按键测试\n第 " + episode + " 集 · " + position / 1000 + " 秒 · " + (playing ? "播放" : "暂停"));
        Log.i(RemoteService.TAG, "test " + action + " episode=" + episode + " ms=" + position);
    }

    @Override protected void onDestroy() {
        session.release();
        super.onDestroy();
    }
}
