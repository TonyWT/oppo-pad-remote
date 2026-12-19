package dev.codex.padremote;

import static dev.codex.padremote.RemoteProfile.CENTER;
import static dev.codex.padremote.RemoteProfile.RIGHT;

import android.graphics.Path;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;

/** Controls the visible video detail screen using the player's own progress track. */
final class XhsVideoControls {
    static final String PACKAGE = "com.xingin.xhs";
    private static final String SEEK_BAR_CLASS = "com.xingin.redview.seekbar.VideoSeekBar";
    private static final int SEEK_SECONDS = 10;

    private XhsVideoControls() {}

    static boolean control(RemoteService service, AccessibilityNodeInfo root, int key) {
        AccessibilityNodeInfo seek = findSeekBar(root);
        if (seek == null) return false;
        Rect track = new Rect();
        try {
            seek.getBoundsInScreen(track);
            if (track.isEmpty()) return false;
            AccessibilityNodeInfo parent = seek.getParent();
            if (parent == null) return false;
            XhsVideoProgress progress;
            try {
                progress = XhsVideoProgress.parse(parent.getContentDescription());
            } finally {
                parent.recycle();
            }
            if (progress == null) return false;
            if (key == CENTER) {
                Rect window = new Rect();
                root.getBoundsInScreen(window);
                if (track.top <= window.top || track.bottom > window.bottom) return false;
                Path tap = new Path();
                tap.moveTo(track.exactCenterX(), (window.top + track.top) / 2f);
                return service.gesture(tap, 60, "Xiaohongshu playback toggle");
            }
            return adjustProgress(service, track, progress, key == RIGHT);
        } finally {
            seek.recycle();
        }
    }

    private static boolean adjustProgress(RemoteService service, Rect track, XhsVideoProgress progress,
            boolean forward) {
        float span = track.width() - 1f;
        float x = track.left + span * progress.fractionAfter(0);
        float target = track.left + span * progress.fractionAfter(forward ? SEEK_SECONDS : -SEEK_SECONDS);
        if (Math.abs(target - x) < 1f) return false;
        float y = track.exactCenterY();
        Path drag = new Path();
        drag.moveTo(x, y);
        int slop = ViewConfiguration.get(service).getScaledTouchSlop();
        if (Math.abs(target - x) <= slop) {
            // Cross touch slop before settling on a nearby target on long videos.
            float anchor = x + (forward ? 2 * slop : -2 * slop);
            if (anchor < track.left || anchor >= track.right) anchor = 2 * x - anchor;
            if (anchor < track.left || anchor >= track.right) return false;
            drag.lineTo(anchor, y);
        }
        drag.lineTo(target, y);
        return service.gesture(drag, 320, "Xiaohongshu seek " + (forward ? "+10s" : "-10s"));
    }

    private static AccessibilityNodeInfo findSeekBar(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(root));
        AccessibilityNodeInfo selected = null;
        int visited = 0;
        try {
            while (!queue.isEmpty() && visited++ < 500) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (!node.isVisibleToUser()) continue;
                    if (TextUtils.equals(SEEK_BAR_CLASS, node.getClassName()) && node.isEnabled()) {
                        Rect bounds = new Rect();
                        node.getBoundsInScreen(bounds);
                        if (bounds.isEmpty()) continue;
                        if (selected != null) return null;
                        selected = AccessibilityNodeInfo.obtain(node);
                    }
                    for (int index = 0; index < node.getChildCount(); index++) {
                        AccessibilityNodeInfo child = node.getChild(index);
                        if (child != null) queue.addLast(child);
                    }
                } finally {
                    node.recycle();
                }
            }
            if (!queue.isEmpty()) return null;
            AccessibilityNodeInfo result = selected;
            selected = null;
            return result;
        } finally {
            if (selected != null) selected.recycle();
            for (AccessibilityNodeInfo node : queue) node.recycle();
        }
    }
}
