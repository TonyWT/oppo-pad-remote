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
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Routes playback commands to the visible app's session or verified video controls. */
final class MediaControls {
    private static final String TAG = RemoteService.TAG;
    private static final String DOUYIN = "com.ss.android.ugc.aweme";
    private static final String DOUYIN_PLAY_CONTROL = DOUYIN + ":id/idl";
    private static final String DOUYIN_VIDEO = DOUYIN + ":id/d4a";
    private static final String DOUYIN_SEEK_BAR = DOUYIN + ":id/qfj";
    private static final String SHORT_DRAMA = "com.cat.readall";
    private static final String SHORT_DRAMA_PLAYER_MARKER = SHORT_DRAMA + ":id/seek_bar_bottom_tracker";
    private static final String SHORT_DRAMA_VIDEO = SHORT_DRAMA + ":id/a89";
    private static final String SHORT_DRAMA_TRACK = SHORT_DRAMA + ":id/gfd";
    private static final String SHORT_DRAMA_THUMB = SHORT_DRAMA + ":id/dmf";
    private static final float SHORT_DRAMA_SEEK_FRACTION = 0.05f;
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
        if ((key == CENTER || !held) && controlVisiblePlayer(visibleApp, key)) return;
        Log.i(TAG, "no foreground media session");
    }

    private boolean controlVisiblePlayer(String visibleApp, int key) {
        if (!DOUYIN.equals(visibleApp) && !SHORT_DRAMA.equals(visibleApp)
                && !XhsVideoControls.PACKAGE.equals(visibleApp)) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        try {
            if (!TextUtils.equals(visibleApp, root.getPackageName())) return false;
            if (XhsVideoControls.PACKAGE.equals(visibleApp)) return XhsVideoControls.control(service, root, key);
            return DOUYIN.equals(visibleApp) ? douyinControl(root, key) : shortDramaControl(root, key);
        } finally {
            root.recycle();
        }
    }

    private boolean douyinControl(AccessibilityNodeInfo root, int key) {
        AccessibilityNodeInfo play = uniqueVisibleView(root, DOUYIN_PLAY_CONTROL);
        if (play == null) return false;
        CharSequence label = play.getContentDescription();
        boolean hasPlayer = play.isClickable() && (TextUtils.equals("播放视频，按钮", label)
                || TextUtils.equals("暂停视频，按钮", label));
        play.recycle();
        if (!hasPlayer) return false;

        // The feed play control can accept ACTION_CLICK without actually changing playback.
        if (key == CENTER) return tapVideo(root, DOUYIN_VIDEO, "Douyin playback toggle");
        AccessibilityNodeInfo seek = uniqueVisibleView(root, DOUYIN_SEEK_BAR);
        if (seek == null) return false;
        try {
            if (!TextUtils.equals("android.widget.SeekBar", seek.getClassName())) return false;
            int action = key == RIGHT ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            boolean moved = seek.performAction(action);
            if (moved) Log.i(TAG, "Douyin progress " + (key == RIGHT ? "forward" : "backward"));
            return moved;
        } finally {
            seek.recycle();
        }
    }

    private boolean shortDramaControl(AccessibilityNodeInfo root, int key) {
        // The short-drama player opened by Wukong exposes a custom track and a separate thumb.
        if (visibleBounds(root, SHORT_DRAMA_PLAYER_MARKER) == null) return false;
        if (key == CENTER) return tapVideo(root, SHORT_DRAMA_VIDEO, "short-drama playback toggle");

        Rect track = visibleBounds(root, SHORT_DRAMA_TRACK);
        Rect thumb = visibleBounds(root, SHORT_DRAMA_THUMB);
        if (track == null || thumb == null || !track.contains(thumb.centerX(), thumb.centerY())) return false;
        float x = thumb.exactCenterX();
        float y = thumb.exactCenterY();
        float step = track.width() * SHORT_DRAMA_SEEK_FRACTION;
        boolean forward = key == RIGHT;
        float next = Math.max(track.left, Math.min(track.right - 1, x + (forward ? step : -step)));
        if (Math.abs(next - x) <= ViewConfiguration.get(service).getScaledTouchSlop()) return false;
        Path drag = new Path();
        drag.moveTo(x, y);
        drag.lineTo(next, y);
        return service.gesture(drag, 320, "short-drama progress " + (forward ? "forward" : "backward"));
    }

    private boolean tapVideo(AccessibilityNodeInfo root, String id, String label) {
        Rect bounds = visibleBounds(root, id);
        if (bounds == null) return false;
        Path tap = new Path();
        tap.moveTo(bounds.exactCenterX(), bounds.exactCenterY());
        return service.gesture(tap, 60, label);
    }

    private static Rect visibleBounds(AccessibilityNodeInfo root, String id) {
        AccessibilityNodeInfo node = uniqueVisibleView(root, id);
        if (node == null) return null;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        node.recycle();
        return bounds.isEmpty() ? null : bounds;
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
