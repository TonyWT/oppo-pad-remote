package dev.codex.padremote;

import android.accessibilityservice.InputMethod;
import android.annotation.TargetApi;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.RemoteException;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

@TargetApi(33)
final class RemoteVoice implements AutoCloseable {
    private static final String TAG = AtvvLink.TAG;
    private static final String BREENO_PACKAGE = "com.heytap.speechassist";
    private final RemoteService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Messenger receiver = new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private final Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
            new ComponentName("dev.codex.padremote", AtvvLink.class.getName()))
            .processNameSuffix("remote_voice").daemon(false).version(5);
    private final Shizuku.OnBinderReceivedListener binderReceived = () -> main.post(this::bind);
    private final Shizuku.OnBinderDeadListener binderLost = () -> main.post(this::disconnect);
    private final Shizuku.OnRequestPermissionResultListener permissionResult = (id, result) -> {
        if (result == PackageManager.PERMISSION_GRANTED) main.post(this::bind);
    };
    private final Runnable reconnect = this::bind;
    private final IBinder.DeathRecipient transportLost = () -> main.post(this::disconnect);
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (closed) return;
            transport = binder;
            Log.i(TAG, "Shizuku voice service connected");
            Parcel data = Parcel.obtain();
            try {
                binder.linkToDeath(transportLost, 0);
                data.writeInterfaceToken(AtvvLink.DESCRIPTOR);
                data.writeStrongBinder(receiver.getBinder());
                if (!binder.transact(AtvvLink.REGISTER, data, null, IBinder.FLAG_ONEWAY)) disconnect();
            } catch (RemoteException failure) {
                disconnect();
            } finally {
                data.recycle();
            }
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            disconnect();
        }
    };
    private boolean binding;
    private boolean closed;
    private boolean pressed;
    private boolean capturing;
    private boolean transcribing;
    private IBinder transport;
    private AccessibilityNodeInfo target;
    private AtvvAudio audio;
    private SenseVoice recognizer; // Accessed only from worker.

    RemoteVoice(RemoteService service) {
        this.service = service;
    }

    void start() {
        Shizuku.addBinderDeadListener(binderLost);
        Shizuku.addRequestPermissionResultListener(permissionResult);
        Shizuku.addBinderReceivedListenerSticky(binderReceived);
    }

    private void bind() {
        if (closed || binding || !Shizuku.pingBinder()) return;
        try {
            if (Shizuku.getUid() != 2000 || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return;
            binding = true;
            Shizuku.bindUserService(args, connection);
            Log.i(TAG, "requested Shizuku voice service");
        } catch (RuntimeException unavailable) {
            binding = false;
            Log.w(TAG, "cannot bind the Shizuku voice service", unavailable);
            main.postDelayed(reconnect, 5000);
        }
    }

    private void disconnect() {
        if (closed) return;
        releaseTransport();
        if (binding && Shizuku.pingBinder()) {
            try { Shizuku.unbindUserService(args, connection, false); }
            catch (RuntimeException unavailable) { Log.w(TAG, "voice service disconnect", unavailable); }
        }
        binding = false;
        service.useRawCenter(false);
        cancel();
        main.removeCallbacks(reconnect);
        main.postDelayed(reconnect, 3000);
    }

    private boolean receive(Message message) {
        if (closed || message.sendingUid != 2000) return true;
        switch (message.what) {
            case AtvvLink.READY:
                Log.i(TAG, "remote microphone connected");
                break;
            case AtvvLink.START:
                begin(message.arg1);
                break;
            case AtvvLink.HOLD:
                beginDictation();
                break;
            case AtvvLink.TAP:
                openAssistant();
                break;
            case AtvvLink.AUDIO:
            case AtvvLink.SYNC:
                if (audio != null) {
                    byte[] data = message.getData().getByteArray("audio");
                    if (data != null && message.what == AtvvLink.AUDIO) audio.append(data);
                    if (data != null && message.what == AtvvLink.SYNC) audio.synchronize(data);
                }
                break;
            case AtvvLink.STOP:
                finish();
                break;
            case AtvvLink.CENTER_STATUS:
                service.useRawCenter(message.arg1 != 0);
                break;
            case AtvvLink.CENTER_KEY:
                service.onRawCenter(message.arg1 != 0, message.getData().getLong("eventTime"));
                break;
            case AtvvLink.CANCELLED:
                if (capturing) notifyUser("录音已中断，请重新按住黑键");
                cancel();
                break;
            case AtvvLink.LOST:
                if (capturing) notifyUser("遥控器已断开");
                cancel();
                break;
            default:
                break;
        }
        return true;
    }

    private void begin(int rate) {
        if (pressed || transcribing || (rate != 8000 && rate != 16000) || locked()) return;
        pressed = true;
        // Keep the first audio frames without moving focus during a possible tap.
        target = findTarget();
        if (target != null) audio = new AtvvAudio(rate);
    }

    private void beginDictation() {
        if (!pressed || capturing) return;
        AccessibilityNodeInfo current = target == null || locked() ? null : findTarget();
        boolean sameEditor = target != null && target.equals(current);
        boolean focused = sameEditor && (current.isFocused()
                || current.performAction(AccessibilityNodeInfo.ACTION_FOCUS));
        if (current != null) current.recycle();
        if (!focused) {
            notifyUser("请先选择要听写的输入框");
            Log.i(TAG, "no unambiguous editor");
            cancel();
            return;
        }
        capturing = true;
        notifyUser("遥控器正在收音，松开黑键结束");
        Log.i(TAG, "remote microphone recording with editor target");
    }

    private void openAssistant() {
        if (!pressed || capturing) return;
        cancel();
        PowerManager power = service.getSystemService(PowerManager.class);
        if (locked() || power == null || !power.isInteractive()) return;
        Intent assist = new Intent(Intent.ACTION_ASSIST).setPackage(BREENO_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            service.startActivity(assist);
            Log.i(TAG, "black-key tap requested Breeno");
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Log.i(TAG, "Breeno assistant unavailable", unavailable);
            notifyUser("当前设备无法唤起小布助手");
        }
    }

    private AccessibilityNodeInfo findTarget() {
        AccessibilityNodeInfo root = applicationRoot();
        if (root == null) return null;
        try {
            AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focused != null) {
                if (editable(focused)) return focused;
                boolean password = focused.isPassword();
                focused.recycle();
                if (password) return null;
            }
            return singleEditor(root);
        } finally {
            root.recycle();
        }
    }

    private AccessibilityNodeInfo applicationRoot() {
        String ime = Settings.Secure.getString(service.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        String imePackage = ime == null ? "" : ime.split("/", 2)[0];
        AccessibilityNodeInfo focused = null;
        AccessibilityNodeInfo active = null;
        for (AccessibilityWindowInfo window : service.getWindows()) {
            try {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || (!window.isFocused() && !window.isActive())) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                CharSequence owner = root.getPackageName();
                if (owner == null || imePackage.contentEquals(owner)) {
                    root.recycle();
                } else if (focused == null && window.isFocused()) {
                    focused = root;
                } else if (active == null && window.isActive()) {
                    active = root;
                } else {
                    root.recycle();
                }
            } finally {
                window.recycle();
            }
        }
        if (focused == null) return active;
        if (active != null) active.recycle();
        return focused;
    }

    private static AccessibilityNodeInfo singleEditor(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(AccessibilityNodeInfo.obtain(root));
        AccessibilityNodeInfo candidate = null;
        int visited = 0;
        boolean ambiguous = false;
        try {
            while (!queue.isEmpty() && visited++ < 500) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (editable(node)) {
                        if (candidate != null) {
                            ambiguous = true;
                            break;
                        }
                        candidate = AccessibilityNodeInfo.obtain(node);
                    }
                    for (int i = 0; i < node.getChildCount(); i++) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) queue.addLast(child);
                    }
                } finally {
                    node.recycle();
                }
            }
            if (!ambiguous && queue.isEmpty()) {
                AccessibilityNodeInfo result = candidate;
                candidate = null;
                return result;
            }
            return null;
        } finally {
            if (candidate != null) candidate.recycle();
            for (AccessibilityNodeInfo node : queue) node.recycle();
        }
    }

    private static boolean editable(AccessibilityNodeInfo node) {
        return node.isVisibleToUser() && node.isEnabled() && node.isEditable() && !node.isPassword();
    }

    private void finish() {
        if (!capturing) return;
        capturing = false;
        float[] pcm = audio.finish();
        int rate = audio.rate;
        audio = null;
        if (pcm.length == 0) {
            Log.i(TAG, "no usable microphone audio");
            notifyUser("没收到足够的遥控器录音");
            cancel();
            return;
        }
        if (!stillFocused()) {
            Log.i(TAG, "original editor no longer has focus on release");
            notifyUser("输入框已切换");
            cancel();
            return;
        }
        transcribing = true;
        Log.i(TAG, "remote microphone stopped, samples=" + pcm.length + " rate=" + rate);
        worker.execute(() -> {
            String recognized = "";
            try {
                if (recognizer == null) recognizer = new SenseVoice(service.getAssets());
                recognized = recognizer.transcribe(pcm, rate);
            } catch (RuntimeException | LinkageError failure) {
                Log.w(TAG, "offline recognition failed", failure);
            }
            String result = recognized;
            main.post(() -> apply(result));
        });
    }

    private void apply(String text) {
        transcribing = false;
        if (closed || target == null) return;
        try {
            if (text.isEmpty()) {
                notifyUser("没有识别到文字");
                return;
            }
            InputMethod method = service.getInputMethod();
            EditorInfo editor = method == null ? null : method.getCurrentInputEditorInfo();
            InputMethod.AccessibilityInputConnection input = method == null ? null : method.getCurrentInputConnection();
            CharSequence owner = target.getPackageName();
            if (!stillFocused() || editor == null || input == null || !method.getCurrentInputStarted()
                    || owner == null || !owner.toString().equals(editor.packageName) || password(editor.inputType)) {
                Log.i(TAG, "original editor has no valid input connection at commit");
                notifyUser("原来的输入框已变化，未填入");
                return;
            }
            input.commitText(text, 1, null);
            Log.i(TAG, "offline dictation committed " + text.length() + " characters");
        } finally {
            cancel();
        }
    }

    private boolean stillFocused() {
        if (locked() || target == null) return false;
        AccessibilityNodeInfo root = applicationRoot();
        if (root == null) return false;
        try {
            AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focused == null) return false;
            try { return target.equals(focused) && editable(focused); }
            finally { focused.recycle(); }
        } finally {
            root.recycle();
        }
    }

    private static boolean password(int inputType) {
        int kind = inputType & android.text.InputType.TYPE_MASK_CLASS;
        int variation = inputType & android.text.InputType.TYPE_MASK_VARIATION;
        if (kind == android.text.InputType.TYPE_CLASS_NUMBER) return variation == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return kind == android.text.InputType.TYPE_CLASS_TEXT
                && (variation == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || variation == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    || variation == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
    }

    private boolean locked() {
        KeyguardManager manager = service.getSystemService(KeyguardManager.class);
        return manager != null && manager.isKeyguardLocked();
    }

    private void notifyUser(String message) {
        Toast.makeText(service, message, Toast.LENGTH_SHORT).show();
    }

    boolean isBusy() {
        return capturing || transcribing;
    }

    void cancel() {
        pressed = false;
        capturing = false;
        audio = null;
        if (target != null) target.recycle();
        target = null;
    }

    private void releaseTransport() {
        if (transport == null) return;
        try { transport.unlinkToDeath(transportLost, 0); }
        catch (NoSuchElementException alreadyDead) { /* The Shizuku service died first. */ }
        transport = null;
    }

    @Override public void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        cancel();
        Shizuku.removeBinderReceivedListener(binderReceived);
        Shizuku.removeBinderDeadListener(binderLost);
        Shizuku.removeRequestPermissionResultListener(permissionResult);
        releaseTransport();
        if (binding && Shizuku.pingBinder()) {
            try { Shizuku.unbindUserService(args, connection, true); }
            catch (RuntimeException unavailable) { Log.w(TAG, "cannot stop voice service", unavailable); }
        }
        worker.execute(() -> {
            if (recognizer != null) recognizer.close();
        });
        worker.shutdown();
    }
}
