package dev.codex.padremote;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import rikka.shizuku.Shizuku;

public final class RemoteActivity extends Activity {
    private static final int TEXT = 0xffeef2f4;
    private static final int VOICE_PERMISSION = 41;
    private final Shizuku.OnRequestPermissionResultListener voicePermission = (request, result) -> {
        if (request == VOICE_PERMISSION) {
            runOnUiThread(() -> notice(result == PackageManager.PERMISSION_GRANTED
                    ? "黑键听写已授权，等待遥控器连接" : "黑键听写尚未授权"));
        }
    };
    private LinearLayout body;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff14191e);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(28), dp(30), dp(28), dp(28));
        scroll.addView(body);
        setContentView(scroll);
        text("平板遥控", 30, 0xffafee68);
        text("输入框内单击确认发送或搜索，长按回车或换行。双击确认切换指针。", 17, TEXT);
        text("单击 / 长按", 14, 0xffafee68);
        for (String row : new String[] {
            "↑    下滑 / 调亮",
            "↓    上滑 / 调暗",
            "←    快退 10 秒 / 上一集",
            "→    快进 10 秒 / 下一集",
            "确认    提交当前输入 / 回车。全局搜索可打开本机应用",
            "Home    桌面 / 双击打开全局搜索",
            "返回    返回",
            "YouTube    微信 / 抖音",
            "Netflix    小红书 / B 站",
            "输入源    打开 VidHub / 最近任务"
        }) text(row, 16, TEXT);
        text("长按调亮度会切换到手动亮度。", 15, 0xffc0cacf);
        text("黑色语音键  单击唤起小布（支持的 ColorOS 设备）。按住用遥控器收音，松开后离线填字。", 15, TEXT);
        button("授权黑键听写（Shizuku）", view -> authorizeVoice());
        if (Build.VERSION.SDK_INT >= 33) Shizuku.addRequestPermissionResultListener(voicePermission);
        button("管理遥控映射权限", view -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button("管理亮度权限", view -> startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        button("打开听写测试", view -> startActivity(new Intent(this, VoiceTestActivity.class)));
        button("测试黑键自动聚焦", view -> startActivity(new Intent(this, VoiceTestActivity.class)
                .putExtra(VoiceTestActivity.AUTO_FOCUS_TEST, true)));
        button("管理媒体控制权限", view -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("打开按键测试", view -> startActivity(new Intent(this, MediaTestActivity.class)));
    }

    private void authorizeVoice() {
        if (Build.VERSION.SDK_INT < 33) {
            notice("黑键听写需要 Android 13 或更新版本");
            return;
        }
        try {
            if (!Shizuku.pingBinder()) {
                notice("请先启动 Shizuku，再回来授权");
            } else if (Shizuku.getUid() != 2000) {
                notice("请使用 Shizuku 的无线调试或 ADB 启动方式");
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                notice("已授权。单击黑键唤起小布，按住黑键听写");
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                notice("请在 Shizuku 的应用管理中允许平板遥控");
            } else {
                Shizuku.requestPermission(VOICE_PERMISSION);
            }
        } catch (RuntimeException unavailable) {
            notice("无法连接 Shizuku，请确认服务正在运行");
        }
    }

    private void notice(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) Shizuku.removeRequestPermissionResultListener(voicePermission);
        super.onDestroy();
    }

    private void button(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(listener);
        body.addView(button, -1, -2);
    }

    private void text(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setPadding(0, dp(4), 0, dp(10));
        body.addView(text);
    }

    private int dp(int count) {
        return Math.round(getResources().getDisplayMetrics().density * count);
    }
}
