package dev.codex.padremote;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class VoiceTestActivity extends Activity {
    static final String AUTO_FOCUS_TEST = "auto_focus_test";
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean focusTest = getIntent().getBooleanExtra(AUTO_FOCUS_TEST, false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (focusTest ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                        : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        if (focusTest) body.setFocusableInTouchMode(true);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad, pad, pad);
        body.setBackgroundColor(0xff14191e);
        setContentView(body);
        TextView title = new TextView(this);
        title.setText("听写测试");
        title.setTextColor(0xffafee68);
        title.setTextSize(27);
        body.addView(title);
        EditText field = new EditText(this);
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(0xffbdc6c9);
        field.setTextSize(22);
        field.setHint("测试文字只留在这里");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setGravity(android.view.Gravity.TOP);
        field.setMinLines(3);
        body.addView(field, -1, -2);
        if (focusTest) {
            title.setText("黑键听写测试");
            body.requestFocus();
            return;
        }
        EditText sendField = new EditText(this);
        sendField.setTextColor(Color.WHITE);
        sendField.setHintTextColor(0xffbdc6c9);
        sendField.setTextSize(20);
        sendField.setHint("发送动作测试，不会发到别处");
        sendField.setSingleLine(true);
        sendField.setImeOptions(EditorInfo.IME_ACTION_SEND);
        body.addView(sendField, -1, -2);
        TextView result = new TextView(this);
        result.setTextColor(0xffafee68);
        body.addView(result, -1, -2);
        sendField.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            result.setText("已收到发送动作，未发送任何消息");
            Log.i(RemoteService.TAG, "local test received send action");
            return true;
        });
        field.requestFocus();
        field.postDelayed(() -> {
            WindowInsetsController controls = field.getWindowInsetsController();
            if (controls != null) controls.show(WindowInsets.Type.ime());
        }, 180);
    }
}
