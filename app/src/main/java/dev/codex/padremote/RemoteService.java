package dev.codex.padremote;

import static dev.codex.padremote.RemoteProfile.BACK;
import static dev.codex.padremote.RemoteProfile.CENTER;
import static dev.codex.padremote.RemoteProfile.DOWN;
import static dev.codex.padremote.RemoteProfile.HOME;
import static dev.codex.padremote.RemoteProfile.INPUT_SOURCE;
import static dev.codex.padremote.RemoteProfile.LEFT;
import static dev.codex.padremote.RemoteProfile.NETFLIX;
import static dev.codex.padremote.RemoteProfile.RIGHT;
import static dev.codex.padremote.RemoteProfile.UP;
import static dev.codex.padremote.RemoteProfile.YOUTUBE;

import android.accessibilityservice.AccessibilityService;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.InputMethod;
import android.annotation.TargetApi;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.util.SparseArray;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.text.TextUtils;
import android.widget.Toast;

public final class RemoteService extends AccessibilityService {
    static final String TAG = "PadRemote";
    private static final long HOLD_MS = 500, BRIGHTNESS_HOLD_MS = 450, DOUBLE_MS = 290;
    private static final int STEP_MS = 38;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SparseArray<Press> presses = new SparseArray<>();
    private CursorView cursor;
    private RemoteVoice remoteVoice;
    private final EditorConfirm editorConfirm = new EditorConfirm(this);
    private final MediaControls mediaControls = new MediaControls(this);
    private final SearchConfirm searchConfirm = new SearchConfirm(this);
    private final Runnable centerTap = this::handleCenterTap;
    private boolean pendingCenter;
    private boolean rawCenter;
    private int pendingCenterWindow;
    private AccessibilityNodeInfo pendingCenterEditor;
    private String pendingCenterText;
    private boolean pendingHome;
    private final Runnable homeTap = () -> {
        pendingHome = false;
        Log.i(TAG, "home sent=" + performGlobalAction(GLOBAL_ACTION_HOME));
    };

    private WindowManager windows;
    private WindowManager.LayoutParams cursorLayout;
    private float x, y;
    private String foreground = "";

    @Override protected void onServiceConnected() {
        windows = getSystemService(WindowManager.class);
        if (remoteVoice == null && Build.VERSION.SDK_INT >= 33) {
            remoteVoice = new RemoteVoice(this);
            remoteVoice.start();
        }
        Log.i(TAG, "accessibility connected");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null
                && !"android".contentEquals(event.getPackageName())) {
            foreground = event.getPackageName().toString();
        }
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        InputDevice device = event.getDevice();
        if (!RemoteProfile.matches(device)) {
            return false;
        }
        int key = event.getScanCode();
        Log.d(TAG, "remote scan=" + key + " keyCode=" + event.getKeyCode()
                + " action=" + event.getAction() + " repeat=" + event.getRepeatCount());
        if (!direction(key) && key != CENTER && key != BACK
                && key != HOME && key != INPUT_SOURCE && key != YOUTUBE && key != NETFLIX) {
            return false;
        }
        if (key == CENTER && rawCenter && RemoteProfile.DEVICE_NAME.equals(device.getName())) return true;
        return handleKey(key, event.getAction(), event.getRepeatCount(), event.getEventTime(), event.isCanceled());
    }

    void useRawCenter(boolean enabled) {
        if (rawCenter == enabled) return;
        rawCenter = enabled;
        presses.remove(CENTER);
        clearCenterTap();
        Log.i(TAG, "Chromecast center input via " + (enabled ? "Shizuku" : "accessibility"));
    }

    void onRawCenter(boolean down, long eventTime) {
        if (!rawCenter || eventTime <= 0) return;
        Log.d(TAG, "raw center " + (down ? "down" : "up"));
        handleKey(CENTER, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, 0, eventTime, false);
    }

    private boolean handleKey(int key, int action, int repeats, long eventTime, boolean canceled) {
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeats != 0 || presses.get(key) != null) return true;
            if (key == CENTER && pendingCenter) handler.removeCallbacks(centerTap);
            Press press = new Press(key, cursor != null, eventTime);
            presses.put(key, press);
            if (press.moving) {
                press.run();
            } else if (press.adjustsBrightness()) {
                handler.postAtTime(press, press.beganAt + BRIGHTNESS_HOLD_MS);
            }
        } else if (action == KeyEvent.ACTION_UP) {
            Press press = presses.get(key);
            if (press == null) return true;
            presses.remove(key);
            handler.removeCallbacks(press);
            if (key == CENTER && canceled) clearCenterTap();
            if (!press.moving && !press.brightnessAdjusted && !canceled) {
                long threshold = press.adjustsBrightness() ? BRIGHTNESS_HOLD_MS : HOLD_MS;
                boolean held = eventTime - press.beganAt >= threshold;
                if (key == CENTER) center(held);
                else perform(key, held);
            }
        }
        return true;
    }

    private final class Press implements Runnable {
        final int key;
        final boolean moving;
        final long beganAt;
        boolean brightnessAdjusted;
        int ticks;

        Press(int key, boolean pointerMode, long beganAt) {
            this.key = key;
            this.moving = pointerMode && direction(key);
            this.beganAt = beganAt;
        }

        boolean adjustsBrightness() {
            return !moving && (key == UP || key == DOWN);
        }

        @Override public void run() {
            if (presses.get(key) != this) return;
            if (adjustsBrightness()) {
                brightnessAdjusted = true;
                brightness(key == UP);
            } else if (moving && cursor != null) {
                moveCursor(key, ticks++);
                handler.postDelayed(this, ticks == 1 ? 230 : STEP_MS);
            }
        }
    }

    private static boolean direction(int key) {
        return key == UP || key == DOWN || key == LEFT || key == RIGHT;
    }

    private void center(boolean held) {
        if (pendingCenter) {
            clearCenterTap();
            if (!held) {
                toggleCursor();
                return;
            }
        }
        if (held) {
            if (cursor != null) tapCursor(600);
            else if (!editorEnter() && !searchConfirm.isActive()) media(CENTER, true);
        } else {
            pendingCenter = true;
            pendingCenterWindow = activeWindowId();
            pendingCenterEditor = focusedEditor();
            CharSequence text = pendingCenterEditor == null || pendingCenterEditor.isPassword()
                    ? null : pendingCenterEditor.getText();
            pendingCenterText = text == null ? null : text.toString();
            handler.postDelayed(centerTap, DOUBLE_MS);
        }
    }

    private void handleCenterTap() {
        boolean sameWindow = pendingCenterWindow == activeWindowId();
        AccessibilityNodeInfo editor = focusedEditor();
        boolean sameEditor = pendingCenterEditor == null ? editor == null
                : editor != null && pendingCenterEditor.equals(editor)
                && (editor.isPassword() || TextUtils.equals(pendingCenterText, editor.getText()));
        clearCenterTap();
        try {
            if (!sameWindow || !sameEditor) return;
            if (cursor == null) confirmTap(editor);
            else tapCursor(60);
        } finally {
            if (editor != null) editor.recycle();
        }
    }

    private void clearCenterTap() {
        handler.removeCallbacks(centerTap);
        pendingCenter = false;
        if (pendingCenterEditor != null) pendingCenterEditor.recycle();
        pendingCenterEditor = null;
        pendingCenterText = null;
    }

    private int activeWindowId() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return -1;
        try {
            return root.getWindowId();
        } finally {
            root.recycle();
        }
    }

    private void confirmTap(AccessibilityNodeInfo editor) {
        if (voiceInProgress()) return;
        if (searchConfirm.isActive()) {
            searchConfirm.openResult();
            return;
        }
        if (editor == null) {
            media(CENTER, false);
        } else if (!editor.isPassword() && !editorConfirm.submit(editor)) {
            Toast.makeText(this, "未找到发送或搜索动作，可双击确认使用指针", Toast.LENGTH_SHORT).show();
            Log.i(TAG, "no explicit editor submit action");
        }
    }

    private boolean voiceInProgress() {
        if (remoteVoice == null || !remoteVoice.isBusy()) return false;
        Toast.makeText(this, "文字上屏后再按确认", Toast.LENGTH_SHORT).show();
        return true;
    }

    private AccessibilityNodeInfo focusedEditor() {
        AccessibilityNodeInfo editor = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (editor == null) return null;
        if (editor.isEditable() && editor.isFocused() && editor.isVisibleToUser() && editor.isEnabled()) {
            return editor;
        }
        editor.recycle();
        return null;
    }

    private boolean hasFocusedEditor() {
        AccessibilityNodeInfo editor = focusedEditor();
        if (editor == null) return false;
        editor.recycle();
        return true;
    }

    @TargetApi(33)
    @Override public InputMethod onCreateInputMethod() {
        return new InputMethod(this);
    }

    private boolean editorEnter() {
        AccessibilityNodeInfo editor = focusedEditor();
        if (editor == null) return false;
        try {
            if (!editor.isPassword() && !voiceInProgress() && !editorConfirm.enter(editor)) {
                Toast.makeText(this, "当前输入框不接收回车", Toast.LENGTH_SHORT).show();
            }
            return true;
        } finally {
            editor.recycle();
        }
    }

    private void perform(int key, boolean held) {
        switch (key) {
            case UP:
            case DOWN:
                if (held) brightness(key == UP);
                else swipe(key == DOWN);
                break;
            case LEFT:
            case RIGHT:
                media(key, held);
                break;
            case BACK:
                Log.i(TAG, "back sent=" + performGlobalAction(GLOBAL_ACTION_BACK));
                break;
            case HOME:
                home(held);
                break;
            case INPUT_SOURCE:
                if (held) {
                    Log.i(TAG, "recents sent=" + performGlobalAction(GLOBAL_ACTION_RECENTS));
                } else {
                    launch("com.oumi.utility.media.hub");
                }
                break;
            case YOUTUBE:
                launch(held ? "com.ss.android.ugc.aweme" : "com.tencent.mm");
                break;
            case NETFLIX:
                launch(held ? "tv.danmaku.bili" : "com.xingin.xhs");
                break;
            default:
                break;
        }
    }

    private void launch(String packageName) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent == null) {
            Toast.makeText(this, "无法打开此应用", Toast.LENGTH_SHORT).show();
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        Log.i(TAG, "launch " + packageName);
    }

    private void home(boolean held) {
        if (pendingHome) {
            handler.removeCallbacks(homeTap);
            pendingHome = false;
            if (!held) {
                Intent search = new Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH)
                        .setPackage("com.heytap.quicksearchbox")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(search);
                    Log.i(TAG, "global search requested");
                } catch (ActivityNotFoundException | SecurityException unavailable) {
                    homeTap.run();
                    Toast.makeText(this, "无法打开全局搜索", Toast.LENGTH_SHORT).show();
                }
                return;
            }
        }
        if (held) {
            homeTap.run();
        } else {
            pendingHome = true;
            handler.postDelayed(homeTap, DOUBLE_MS);
        }
    }

    private void brightness(boolean raise) {
        if (!Settings.System.canWrite(this)) {
            Toast.makeText(this, "请在平板遥控中允许修改系统设置", Toast.LENGTH_SHORT).show();
            return;
        }
        int prior = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
        if (prior < 0 || prior > 255) {
            Toast.makeText(this, "无法读取系统亮度范围", Toast.LENGTH_SHORT).show();
            return;
        }

        float slider = displayBrightnessPercentage();
        int step = 16;
        int minimum = 5;
        if (Float.isFinite(slider) && slider >= 0 && slider <= 100) {
            float targetSlider = Math.max(2, Math.min(100, slider + (raise ? 6 : -6)));
            double delta = Math.abs(sliderToLinear(targetSlider) - sliderToLinear(slider));
            step = Math.max(1, (int) Math.round(254 * delta));
            minimum = 1;
        }
        int target = Math.max(minimum, Math.min(255, prior + (raise ? step : -step)));
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        boolean applied = Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, target);
        if (applied) {
            String label = target == prior ? (raise ? "已是最高亮度" : "已是最低亮度")
                    : (raise ? "亮度已调高" : "亮度已调低");
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show();
        }
        Log.i(TAG, "brightness " + prior + " -> " + target + " applied=" + applied);
    }

    private float displayBrightnessPercentage() {
        if (Build.VERSION.SDK_INT < 36) return Float.NaN;
        try {
            // Public since 36.1. Keep compiling against SDK 35 for older tablets.
            int unit = DisplayManager.class.getField("BRIGHTNESS_UNIT_PERCENTAGE").getInt(null);
            return (float) DisplayManager.class.getMethod("getBrightness", int.class, int.class)
                    .invoke(getSystemService(DisplayManager.class), Display.DEFAULT_DISPLAY, unit);
        } catch (ReflectiveOperationException | SecurityException unavailable) {
            return Float.NaN;
        }
    }

    private static double sliderToLinear(float percent) {
        // Android's system brightness slider uses a hybrid log-gamma curve.
        double gamma = percent / 100.0;
        if (gamma <= 0.5) return gamma * gamma / 3.0;
        return (Math.exp((gamma - 0.55991073) / 0.17883277) + 0.28466892) / 12.0;
    }

    private void media(int key, boolean held) {
        if (!searchConfirm.isActive() && !hasFocusedEditor()) {
            mediaControls.control(foregroundPackage(), key, held);
        }
    }

    private String foregroundPackage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return foreground;
        CharSequence activePackage = root.getPackageName();
        root.recycle();
        return activePackage == null ? foreground : activePackage.toString();
    }

    private Rect bounds() {
        return windows.getMaximumWindowMetrics().getBounds();
    }

    private void swipe(boolean up) {
        Rect area = bounds();
        if (!biliScrollArea(area)) return;
        float centerX = area.left + area.width() * 0.51f;
        float lower = area.top + area.height() * 0.72f;
        float upper = area.top + area.height() * 0.29f;
        Path path = new Path();
        path.moveTo(centerX, up ? lower : upper);
        path.lineTo(centerX, up ? upper : lower);
        gesture(path, 290, up ? "swipe up" : "swipe down");
    }

    private boolean biliScrollArea(Rect area) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return true;
        try {
            String pkg = "tv.danmaku.bili";
            if (!pkg.equals(root.getPackageName())) return true;
            Rect player = visibleViewBounds(root, pkg + ":id/video_area_float_layer_container");
            if (player == null) return true;
            Rect content = visibleViewBounds(root, pkg + ":id/content_container");
            if (content == null || !area.intersect(content) || Rect.intersects(area, player)) {
                // The fullscreen player has no separate pane for page scrolling.
                Log.i(TAG, "Bilibili player has no separate scroll area");
                return false;
            }
            Log.i(TAG, "Bilibili swipe in content area " + area);
            return true;
        } finally {
            root.recycle();
        }
    }

    private static Rect visibleViewBounds(AccessibilityNodeInfo root, String viewId) {
        Rect largest = null;
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByViewId(viewId)) {
            try {
                if (!node.isVisibleToUser()) continue;
                Rect candidate = new Rect();
                node.getBoundsInScreen(candidate);
                if (candidate.isEmpty()) continue;
                if (largest == null || candidate.width() * candidate.height() > largest.width() * largest.height()) {
                    largest = candidate;
                }
            } finally {
                node.recycle();
            }
        }
        return largest;
    }

    private void toggleCursor() {
        if (cursor != null) {
            removeCursor();
            Toast.makeText(this, "视频模式", Toast.LENGTH_SHORT).show();
            return;
        }
        Rect area = bounds();
        x = area.width() * 0.5f;
        y = area.height() * 0.5f;
        int size = Math.round(38 * getResources().getDisplayMetrics().density);
        cursor = new CursorView();
        cursorLayout = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        cursorLayout.gravity = Gravity.TOP | Gravity.LEFT;
        cursorLayout.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        positionCursor(area);
        windows.addView(cursor, cursorLayout);
        Toast.makeText(this, "指针模式", Toast.LENGTH_SHORT).show();
        Log.i(TAG, "cursor visible");
    }

    private void positionCursor(Rect area) {
        x = Math.max(4, Math.min(area.width() - 5, x));
        y = Math.max(4, Math.min(area.height() - 5, y));
        cursorLayout.x = Math.round(x) - cursorLayout.width / 2;
        cursorLayout.y = Math.round(y) - cursorLayout.height / 2;
    }

    private void moveCursor(int key, int ticks) {
        Rect area = bounds();
        float step = Math.min(area.width(), area.height()) * (0.024f + Math.min(ticks, 8) * 0.004f);
        if (key == LEFT) x -= step;
        else if (key == RIGHT) x += step;
        else if (key == UP) y -= step;
        else y += step;
        positionCursor(area);
        windows.updateViewLayout(cursor, cursorLayout);
        if (ticks == 0) Log.i(TAG, "cursor move " + key + " " + (int) x + "," + (int) y);
    }

    private void tapCursor(int duration) {
        Path path = new Path();
        path.moveTo(x, y);
        gesture(path, duration, "cursor tap " + (int) x + "," + (int) y);
    }

    boolean gesture(Path path, int duration, String label) {
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration)).build();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription result) {
                Log.i(TAG, label + " completed");
            }

            @Override public void onCancelled(GestureDescription result) {
                Log.i(TAG, label + " cancelled");
            }
        }, handler);
        if (!accepted) Log.w(TAG, label + " rejected");
        return accepted;
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (cursor != null) {
            Rect area = bounds();
            x = area.width() * 0.5f;
            y = area.height() * 0.5f;
            positionCursor(area);
            windows.updateViewLayout(cursor, cursorLayout);
        }
    }

    private void removeCursor() {
        if (cursor == null) return;
        windows.removeView(cursor);
        cursor = null;
        Log.i(TAG, "cursor hidden");
    }

    @Override public void onInterrupt() {
        handler.removeCallbacksAndMessages(null);
        presses.clear();
        clearCenterTap();
        pendingHome = false;
        removeCursor();
    }

    @Override public void onDestroy() {
        onInterrupt();
        if (remoteVoice != null) {
            remoteVoice.close();
            remoteVoice = null;
        }
        super.onDestroy();
    }

    private final class CursorView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CursorView() {
            super(RemoteService.this);
        }

        @Override protected void onDraw(Canvas canvas) {
            float center = getWidth() * 0.5f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(center * 0.17f);
            canvas.drawCircle(center, center, center * 0.64f, paint);
            paint.setColor(0xffafee68);
            paint.setStrokeWidth(center * 0.09f);
            canvas.drawCircle(center, center, center * 0.64f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(center, center, center * 0.12f, paint);
        }
    }
}
