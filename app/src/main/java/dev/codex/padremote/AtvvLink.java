package dev.codex.padremote;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.Handler;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Runs under the ADB shell identity granted through an authorized Shizuku session. */
@TargetApi(33)
// This class is created by Shizuku as shell. The app process never calls these GATT APIs.
@SuppressLint("MissingPermission")
public final class AtvvLink extends Binder {
    static final String TAG = "PadRemoteVoice";
    static final String DESCRIPTOR = "dev.codex.padremote.AtvvLink";
    static final int REGISTER = IBinder.FIRST_CALL_TRANSACTION;
    private static final int DESTROY = 16777115;
    static final int START = 1, AUDIO = 2, SYNC = 3, STOP = 4, LOST = 5, READY = 6, CANCELLED = 7;
    static final int CENTER_STATUS = 8, CENTER_KEY = 9;
    static final int TAP = 10, HOLD = 11;
    static final int MAX_SECONDS = 60;
    private static final long HOLD_MS = 350;
    private static final int RETRY_MS = 10000;
    private static final UUID SERVICE = uuid(1), TX = uuid(2), VOICE = uuid(3), CONTROL = uuid(4);
    private static final UUID CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reconnect = this::connect;
    private final Runnable connectionTimeout = this::retry;
    private final Runnable discover = this::discover;
    private final Runnable endLimit = () -> finish(true, false);
    private final Runnable extend = this::extendCapture;
    private final Runnable hold = this::beginHold;
    private final DeathRecipient recipient = () -> handler.post(this::exit);
    private Messenger client;
    private RemoteCenterInput centerInput;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic tx;
    private BluetoothGattCharacteristic audio;
    private boolean frameworkInitialized;
    private boolean discovering;
    private boolean ready;
    private int stream = -1;
    private int packets;
    private long startedAt;
    private boolean held;

    public AtvvLink(Context context) {
        this.context = context;
    }

    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
        if (code == DESTROY) {
            if (Binder.getCallingUid() != android.os.Process.myUid()) return false;
            handler.post(this::exit);
            return true;
        }
        if (code != REGISTER) return super.onTransact(code, data, reply, flags);
        data.enforceInterface(DESCRIPTOR);
        try {
            if (Binder.getCallingUid() != context.getPackageManager().getPackageUid("dev.codex.padremote", 0)) {
                throw new SecurityException("Voice receiver must belong to the remote app");
            }
        } catch (PackageManager.NameNotFoundException gone) {
            return false;
        }
        IBinder destination = data.readStrongBinder();
        if (destination != null) handler.post(() -> register(destination));
        return true;
    }

    private void register(IBinder destination) {
        shutdown();
        try {
            destination.linkToDeath(recipient, 0);
            client = new Messenger(destination);
            centerInput = new RemoteCenterInput(new RemoteCenterInput.Listener() {
                @Override public void onAvailable(boolean available) {
                    handler.post(() -> send(CENTER_STATUS, available ? 1 : 0, null));
                }

                @Override public void onCenter(boolean down, long eventTime) {
                    handler.post(() -> {
                        Message message = Message.obtain(null, CENTER_KEY, down ? 1 : 0, 0);
                        message.getData().putLong("eventTime", eventTime);
                        send(message);
                    });
                }
            });
            connect();
        } catch (RemoteException gone) {
            client = null;
        }
    }

    private static UUID uuid(int part) {
        return UUID.fromString("ab5e000" + part + "-5a21-4f05-bc7d-af01f617b664");
    }

    private void connect() {
        if (client == null || gatt != null) return;
        try {
            Context shell = context.createPackageContext("com.android.shell", 0);
            BluetoothManager manager = shell.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null) {
                // The standalone Shizuku process has not run Android's app startup initializer.
                Class<?> initializer = Class.forName("android.bluetooth.BluetoothFrameworkInitializer");
                Class<?> serviceType = Class.forName("android.os.BluetoothServiceManager");
                if (!frameworkInitialized) {
                    initializer.getMethod("setBluetoothServiceManager", serviceType)
                            .invoke(null, serviceType.getConstructor().newInstance());
                    frameworkInitialized = true;
                }
                adapter = BluetoothAdapter.getDefaultAdapter();
            }
            if (adapter != null && adapter.isEnabled()) {
                BluetoothDevice remote = null;
                for (BluetoothDevice candidate : adapter.getBondedDevices()) {
                    if (!RemoteProfile.DEVICE_NAME.equals(candidate.getName())) continue;
                    if (remote != null) {
                        Log.w(TAG, "more than one matching bonded remote");
                        retry();
                        return;
                    }
                    remote = candidate;
                }
                if (remote != null) {
                    gatt = remote.connectGatt(shell, false, callback, BluetoothDevice.TRANSPORT_LE,
                            BluetoothDevice.PHY_LE_1M_MASK, handler);
                }
            }
            if (gatt == null) retry();
            else handler.postDelayed(connectionTimeout, RETRY_MS);
        } catch (Exception unavailable) {
            Log.w(TAG, "remote connection unavailable", unavailable);
            retry();
        }
    }

    private void discover() {
        if (gatt != null && !discovering) discovering = gatt.discoverServices();
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt link, int status, int state) {
            if (link != gatt) return;
            if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
                if (!gatt.requestMtu(247)) discover();
                else handler.postDelayed(discover, 900);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                Log.i(TAG, "ATVV disconnected status=" + status);
                retry();
            }
        }

        @Override public void onMtuChanged(BluetoothGatt link, int mtu, int status) {
            if (link == gatt) discover();
        }

        @Override public void onServicesDiscovered(BluetoothGatt link, int status) {
            if (link != gatt) return;
            BluetoothGattService service = link.getService(SERVICE);
            if (status != BluetoothGatt.GATT_SUCCESS || service == null) {
                retry();
                return;
            }
            tx = service.getCharacteristic(TX);
            audio = service.getCharacteristic(VOICE);
            BluetoothGattCharacteristic ctl = service.getCharacteristic(CONTROL);
            if (tx == null || audio == null || ctl == null || !subscribe(ctl)) retry();
        }

        @Override public void onDescriptorWrite(BluetoothGatt link, BluetoothGattDescriptor descriptor, int status) {
            if (link != gatt) return;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                retry();
            } else if (CONTROL.equals(descriptor.getCharacteristic().getUuid())) {
                if (!subscribe(audio)) retry();
            } else if (VOICE.equals(descriptor.getCharacteristic().getUuid())) {
                if (!write((byte) 0x0a, (byte) 1, (byte) 0, (byte) 0, (byte) 3, (byte) 3)) retry();
            }
        }

        @Override public void onCharacteristicChanged(BluetoothGatt link, BluetoothGattCharacteristic c, byte[] data) {
            if (link != gatt || data.length == 0) return;
            if (CONTROL.equals(c.getUuid())) control(data);
            else if (VOICE.equals(c.getUuid()) && stream >= 0) {
                packets++;
                send(AUDIO, 0, data);
            }
        }
    };

    private boolean subscribe(BluetoothGattCharacteristic c) {
        BluetoothGattDescriptor ccc = c.getDescriptor(CCC);
        byte[] enabled = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        return ccc != null && gatt.setCharacteristicNotification(c, true)
                && gatt.writeDescriptor(ccc, enabled) == BluetoothStatusCodes.SUCCESS;
    }

    private boolean write(byte... command) {
        if (gatt == null || tx == null) return false;
        int type = (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        return gatt.writeCharacteristic(tx, command, type) == BluetoothStatusCodes.SUCCESS;
    }

    private void control(byte[] data) {
        int opcode = data[0] & 255;
        if (opcode == 0x0b && data.length >= 5 && data[1] == 1 && data[2] == 0 && data[4] == 3) {
            ready = true;
            handler.removeCallbacks(connectionTimeout);
            Log.i(TAG, "ATVV hold-to-talk ready");
            send(READY, 0, null);
        } else if (ready && opcode == 4 && data.length >= 4 && data[1] == 3
                && (data[2] == 1 || data[2] == 2)) {
            if (stream >= 0) finish(false, false);
            stream = data[3] & 255;
            packets = 0;
            startedAt = SystemClock.uptimeMillis();
            held = false;
            send(START, data[2] == 2 ? 16000 : 8000, null);
            handler.postAtTime(hold, startedAt + HOLD_MS);
            handler.postDelayed(endLimit, MAX_SECONDS * 1000L);
            handler.postDelayed(extend, 8000);
        } else if (stream >= 0 && opcode == 0) {
            finish(false, data.length >= 2 && data[1] == 2);
        } else if (stream >= 0 && opcode == 10) {
            send(SYNC, 0, data);
        }
    }

    private void extendCapture() {
        if (stream < 0) return;
        write((byte) 0x0e, (byte) stream);
        handler.postDelayed(extend, 8000);
    }

    private void beginHold() {
        if (stream < 0 || held) return;
        held = true;
        send(HOLD, 0, null);
    }

    private void finish(boolean closeMic, boolean released) {
        if (stream < 0) return;
        long duration = SystemClock.uptimeMillis() - startedAt;
        if (released && duration >= HOLD_MS) beginHold();
        if (closeMic) write((byte) 0x0d, (byte) stream);
        stream = -1;
        Log.i(TAG, "ATVV stopped, released=" + released + " durationMs=" + duration
                + " held=" + held + " packets=" + packets);
        handler.removeCallbacks(hold);
        handler.removeCallbacks(endLimit);
        handler.removeCallbacks(extend);
        if (!released) send(CANCELLED, 0, null);
        else send(held ? STOP : TAP, 0, null);
    }

    private void send(int event, int arg, byte[] audioData) {
        Message message = Message.obtain(null, event, arg, 0);
        if (audioData != null) message.getData().putByteArray("audio", audioData);
        send(message);
    }

    private void send(Message message) {
        if (client == null) {
            message.recycle();
            return;
        }
        try {
            client.send(message);
        } catch (RemoteException gone) {
            handler.post(this::exit);
        }
    }

    private void retry() {
        closeLink();
        send(LOST, 0, null);
        if (client != null) handler.postDelayed(reconnect, RETRY_MS);
    }

    private void closeLink() {
        handler.removeCallbacks(reconnect);
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(discover);
        handler.removeCallbacks(hold);
        handler.removeCallbacks(endLimit);
        handler.removeCallbacks(extend);
        if (gatt != null) gatt.close();
        gatt = null;
        tx = null;
        audio = null;
        discovering = false;
        ready = false;
        stream = -1;
    }

    private void shutdown() {
        closeLink();
        if (centerInput != null) centerInput.close();
        centerInput = null;
        if (client != null) {
            try { client.getBinder().unlinkToDeath(recipient, 0); }
            catch (NoSuchElementException alreadyDead) { /* The client died first. */ }
        }
        client = null;
    }

    private void exit() {
        shutdown();
        System.exit(0);
    }
}
