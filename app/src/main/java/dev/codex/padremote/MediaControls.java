package dev.codex.padremote;

import static dev.codex.padremote.RemoteProfile.CENTER;
import static dev.codex.padremote.RemoteProfile.RIGHT;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

/** Routes playback commands only to a session owned by the visible app. */
final class MediaControls {
    private static final String TAG = RemoteService.TAG;
    private final Context context;

    MediaControls(Context context) {
        this.context = context;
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
        Log.i(TAG, "no foreground media session");
    }

    private MediaController foregroundController(String visibleApp) {
        MediaSessionManager sessions = context.getSystemService(MediaSessionManager.class);
        try {
            for (MediaController controller : sessions.getActiveSessions(new ComponentName(context, MediaAccess.class))) {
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
