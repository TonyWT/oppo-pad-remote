package dev.codex.padremote;

import android.accessibilityservice.InputMethod;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import java.util.ArrayDeque;

final class EditorConfirm {
    private static final String WECHAT_EDIT = "com.tencent.mm:id/bkk";
    private static final String WECHAT_COMPOSER = "com.tencent.mm:id/qhl";
    private static final String WECHAT_SEND = "com.tencent.mm:id/bql";
    private static final String CHATGPT = "com.openai.chatgpt";
    private final RemoteService service;

    EditorConfirm(RemoteService service) {
        this.service = service;
    }

    boolean submit(AccessibilityNodeInfo editor) {
        if (!hasText(editor)) return true;
        AccessibilityNodeInfo button = findChatButton(editor);
        if (button != null) {
            try {
                boolean requested = button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (requested) Log.i(RemoteService.TAG, "chat send requested in " + editor.getPackageName());
                return requested;
            } finally {
                button.recycle();
            }
        }
        if (isWeChatComposer(editor) || Build.VERSION.SDK_INT < 33) return false;
        InputMethod method = editorMethod(editor);
        if (method == null) return false;
        int action = submitAction(method.getCurrentInputEditorInfo());
        if (action == 0) return false;
        method.getCurrentInputConnection().performEditorAction(action);
        Log.i(RemoteService.TAG, "editor submit action " + action);
        return true;
    }

    boolean enter(AccessibilityNodeInfo editor) {
        if (Build.VERSION.SDK_INT < 33) return false;
        InputMethod method = editorMethod(editor);
        if (method == null) return false;
        EditorInfo info = method.getCurrentInputEditorInfo();
        InputMethod.AccessibilityInputConnection input = method.getCurrentInputConnection();
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if ((info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 || isWeChatComposer(editor)
                || (CHATGPT.contentEquals(packageName(editor)) && action != EditorInfo.IME_ACTION_SEARCH)) {
            input.commitText("\n", 1, null);
            Log.i(RemoteService.TAG, "editor newline");
        } else {
            long when = SystemClock.uptimeMillis();
            input.sendKeyEvent(new KeyEvent(when, when, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0));
            input.sendKeyEvent(new KeyEvent(when, when, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
            Log.i(RemoteService.TAG, "editor Enter key");
        }
        return true;
    }

    private InputMethod editorMethod(AccessibilityNodeInfo editor) {
        if (Build.VERSION.SDK_INT < 33) return null;
        InputMethod method = service.getInputMethod();
        if (method == null || !method.getCurrentInputStarted() || method.getCurrentInputConnection() == null) {
            return null;
        }
        EditorInfo info = method.getCurrentInputEditorInfo();
        if (info == null || !packageName(editor).equals(info.packageName)) return null;
        return method;
    }

    static int submitAction(EditorInfo info) {
        if (info.actionLabel != null && info.actionId != 0) {
            String label = info.actionLabel.toString().trim();
            if (isSendLabel(label) || label.equals("搜索") || label.equals("搜尋")
                    || label.equalsIgnoreCase("Search")) return info.actionId;
        }
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        return action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_SEARCH ? action : 0;
    }

    static AccessibilityNodeInfo findChatButton(AccessibilityNodeInfo editor) {
        if (!editor.isEditable() || !editor.isVisibleToUser() || !editor.isEnabled()
                || editor.isPassword() || !hasText(editor)) return null;
        if (isWeChatComposer(editor)) {
            AccessibilityNodeInfo ancestor = editor.getParent();
            for (int depth = 0; ancestor != null && depth < 10; depth++) {
                if (WECHAT_COMPOSER.equals(ancestor.getViewIdResourceName())) {
                    try {
                        return findSendInComposer(ancestor, true);
                    } finally {
                        ancestor.recycle();
                    }
                }
                AccessibilityNodeInfo parent = ancestor.getParent();
                ancestor.recycle();
                ancestor = parent;
            }
            if (ancestor != null) ancestor.recycle();
        } else if (CHATGPT.contentEquals(packageName(editor))) {
            AccessibilityNodeInfo wrapper = editor.getParent();
            if (wrapper == null) return null;
            AccessibilityNodeInfo composer = wrapper.getParent();
            wrapper.recycle();
            if (composer != null) {
                try {
                    return findSendInComposer(composer, false);
                } finally {
                    composer.recycle();
                }
            }
        }
        return null;
    }

    private static boolean hasText(AccessibilityNodeInfo editor) {
        CharSequence text = editor.getText();
        return !editor.isShowingHintText() && text != null && !text.toString().trim().isEmpty();
    }

    private static boolean isWeChatComposer(AccessibilityNodeInfo editor) {
        return "com.tencent.mm".equals(packageName(editor)) && WECHAT_EDIT.equals(editor.getViewIdResourceName());
    }

    private static String packageName(AccessibilityNodeInfo editor) {
        CharSequence owner = editor.getPackageName();
        return owner == null ? "" : owner.toString();
    }

    private static AccessibilityNodeInfo findSendInComposer(AccessibilityNodeInfo composer, boolean wechat) {
        Rect composerBounds = new Rect();
        composer.getBoundsInScreen(composerBounds);
        if (composerBounds.isEmpty()) return null;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(composer));
        AccessibilityNodeInfo match = null;
        int visited = 0;
        try {
            while (!queue.isEmpty() && visited++ < 150) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (!node.isVisibleToUser()) continue;
                    if ((!wechat || WECHAT_SEND.equals(node.getViewIdResourceName()))
                            && (isSendLabel(node.getText()) || isSendLabel(node.getContentDescription()))) {
                        AccessibilityNodeInfo clickable = clickableSend(node, composer, composerBounds, wechat);
                        if (clickable != null) {
                            if (match == null) match = clickable;
                            else {
                                boolean same = match.equals(clickable);
                                clickable.recycle();
                                if (!same) return null;
                            }
                        }
                    }
                    for (int i = 0; i < node.getChildCount(); i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) queue.addLast(child);
                    }
                } finally {
                    node.recycle();
                }
            }
            if (!queue.isEmpty()) return null;
            AccessibilityNodeInfo result = match;
            match = null;
            return result;
        } finally {
            if (match != null) match.recycle();
            for (AccessibilityNodeInfo node : queue) node.recycle();
        }
    }

    private static AccessibilityNodeInfo clickableSend(AccessibilityNodeInfo label,
            AccessibilityNodeInfo composer, Rect composerBounds, boolean wechat) {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain(label);
        for (int depth = 0; node != null && depth < 3; depth++) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (node.equals(composer) || bounds.isEmpty()) break;
            // WeChat pads the button slightly past the bottom of its composer.
            if (!(wechat ? Rect.intersects(composerBounds, bounds) : composerBounds.contains(bounds))) break;
            if (node.isVisibleToUser() && node.isEnabled() && node.isClickable()
                    && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)) return node;
            if (wechat) break;
            AccessibilityNodeInfo parent = node.getParent();
            node.recycle();
            node = parent;
        }
        if (node != null) node.recycle();
        return null;
    }

    private static boolean isSendLabel(CharSequence label) {
        if (label == null) return false;
        String value = label.toString().trim();
        return value.equals("发送") || value.equals("发送消息") || value.equals("發送訊息")
                || value.equalsIgnoreCase("Send") || value.equalsIgnoreCase("Send message")
                || value.equalsIgnoreCase("Send prompt");
    }
}
