package dev.codex.padremote;

import static dev.codex.padremote.RemoteProfile.CENTER;
import static dev.codex.padremote.RemoteProfile.RIGHT;

import android.content.ComponentName;
import android.graphics.Path;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Routes playback commands only to a session owned by the visible app. */
final class MediaControls {
    private static final String TAG = RemoteService.TAG;
    private static final String DOUYIN = "com.ss.android.ugc.aweme";
    private static final String DOUYIN_PLAY_CONTROL = DOUYIN + ":id/idl";
    private static final String DOUYIN_VIDEO = DOUYIN + ":id/d4a";
    private static final String DOUYIN_SEEK_BAR = DOUYIN + ":id/qfj";
    private final RemoteService service;

    MediaControls(RemoteService service) {
        this.service = service;
    }

    void control(String visibleApp, int key, boolean held) {
        boolean forward = key == RIGHT;
        int fallback = key == CENTER ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                : held ? (forward ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                : (forward ? KeyEvent.KEYCODE_MEDIA_FAST_FORWARD : KeyEvent.KEYCODE_MEDIA_REWIND);
        MediaController selected = foregroundController(visibleApp);
        if (selected != null) {
            PlaybackState state = selected.getPlaybackState();
            long actions = state.getActions();
            MediaController.TransportControls controls = selected.getTransportControls();
            if (key == CENTER) {
                int status = state.getState();
                boolean playing = status == PlaybackState.STATE_PLAYING
                        || status == PlaybackState.STATE_BUFFERING;
                if ((actions & (playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)) != 0) {
                    if (playing) controls.pause();
                    else controls.play();
                    Log.i(TAG, "media " + (playing ? "pause" : "play") + " " + selected.getPackageName());
                    return;
                }
            } else if (held) {
                long action = forward ? PlaybackState.ACTION_SKIP_TO_NEXT : PlaybackState.ACTION_SKIP_TO_PREVIOUS;
                if ((actions & action) != 0) {
                    if (forward) controls.skipToNext();
                    else controls.skipToPrevious();
                    Log.i(TAG, "media " + (forward ? "next" : "previous") + " " + selected.getPackageName());
                    return;
                }
            } else if ((actions & PlaybackState.ACTION_SEEK_TO) != 0 && state.getPosition() >= 0) {
                long position = state.getPosition();
                if (state.getState() == PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime() > 0) {
                    position += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime())
                            * state.getPlaybackSpeed());
                }
                long target = Math.max(0, position + (forward ? 10000 : -10000));
                MediaMetadata metadata = selected.getMetadata();
                if (metadata != null && metadata.getLong(MediaMetadata.METADATA_KEY_DURATION) > 0) {
                    target = Math.min(target, metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
                }
                controls.seekTo(target);
                Log.i(TAG, "media seek " + target + " " + selected.getPackageName());
                return;
            }
            selected.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, fallback));
            selected.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, fallback));
            Log.i(TAG, "media button " + fallback + " " + selected.getPackageName());
            return;
        }
        if (DOUYIN.equals(visibleApp) && (key == CENTER || !held) && douyinControl(key)) return;
        Log.i(TAG, "no foreground media session");
    }

    private boolean douyinControl(int key) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        try {
            if (!TextUtils.equals(DOUYIN, root.getPackageName())) return false;
            AccessibilityNodeInfo play = uniqueVisibleView(root, DOUYIN_PLAY_CONTROL);
            if (play == null) return false;
            CharSequence label = play.getContentDescription();
            boolean hasPlayer = play.isClickable() && (TextUtils.equals("播放视频，按钮", label)
                    || TextUtils.equals("暂停视频，按钮", label));
            play.recycle();
            if (!hasPlayer) return false;

            boolean toggle = key == CENTER;
            AccessibilityNodeInfo target = uniqueVisibleView(root, toggle ? DOUYIN_VIDEO : DOUYIN_SEEK_BAR);
            if (target == null) return false;
            try {
                if (toggle) {
                    // On this feed the play control reports a successful accessibility click even
                    // when playback does not change. A single tap in the video surface toggles it.
                    Rect bounds = new Rect();
                    target.getBoundsInScreen(bounds);
                    if (bounds.isEmpty()) return false;
                    Path tap = new Path();
                    tap.moveTo(bounds.exactCenterX(), bounds.exactCenterY());
                    return service.gesture(tap, 60, "Douyin playback toggle");
                }
                if (!TextUtils.equals("android.widget.SeekBar", target.getClassName())) return false;
                int action = key == RIGHT ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
                boolean moved = target.performAction(action);
                if (moved) Log.i(TAG, "Douyin progress " + (key == RIGHT ? "forward" : "backward"));
                return moved;
            } finally {
                target.recycle();
            }
        } finally {
            root.recycle();
        }
    }

    private static AccessibilityNodeInfo uniqueVisibleView(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByViewId(id);
        AccessibilityNodeInfo selected = null;
        boolean ambiguous = false;
        for (AccessibilityNodeInfo node : matches) {
            if (node.isVisibleToUser() && node.isEnabled()) {
                if (selected == null) {
                    selected = node;
                    continue;
                }
                ambiguous = true;
            }
            node.recycle();
        }
        if (!ambiguous) return selected;
        selected.recycle();
        return null;
    }

    private MediaController foregroundController(String visibleApp) {
        MediaSessionManager sessions = service.getSystemService(MediaSessionManager.class);
        try {
            for (MediaController controller : sessions.getActiveSessions(new ComponentName(service, MediaAccess.class))) {
                if (controller.getPackageName().equals(visibleApp) && controller.getPlaybackState() != null) {
                    return controller;
                }
            }
        } catch (SecurityException denied) {
            Log.i(TAG, "media session list unavailable: " + denied.getMessage());
        }
        return null;
    }
}
