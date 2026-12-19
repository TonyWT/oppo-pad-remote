package dev.codex.padremote;

import android.os.FileObserver;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Observes only the Chromecast Remote's KEY_SELECT from the authorized shell service. */
final class RemoteCenterInput implements AutoCloseable {
    interface Listener {
        void onAvailable(boolean available);
        void onCenter(boolean down, long eventTime);
    }

    private static final Pattern DEVICE = Pattern.compile("add device \\d+: (/dev/input/event\\d+)");
    private static final Pattern NAME = Pattern.compile("name:\\s*\""
            + Pattern.quote(RemoteProfile.DEVICE_NAME) + "\"");
    private static final Pattern CENTER = Pattern.compile(
            "^\\[\\s*(\\d+)\\.(\\d{6})\\]\\s+EV_KEY\\s+KEY_SELECT\\s+(DOWN|UP)\\s*$");
    private final Listener listener;
    private final Thread worker;
    private volatile boolean closed;
    private Process process;

    RemoteCenterInput(Listener listener) {
        this.listener = listener;
        worker = new Thread(this::watch, "padremote-center");
        worker.start();
    }

    private void watch() {
        while (!closed) {
            try {
                String path = findRemote();
                if (path != null) watchCenter(path);
            } catch (IOException | ErrnoException error) {
                if (!closed) Log.w(AtvvLink.TAG, "remote center input unavailable", error);
            }
            if (!closed) {
                try { Thread.sleep(2000); }
                catch (InterruptedException stopped) { return; }
            }
        }
    }

    private String findRemote() throws IOException {
        Process listing = launch("-lp");
        if (listing == null) return null;
        String current = null;
        String remote = null;
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(listing.getInputStream()))) {
            for (String line; (line = lines.readLine()) != null; ) {
                Matcher device = DEVICE.matcher(line);
                if (device.matches()) {
                    current = device.group(1);
                } else if (current != null && NAME.matcher(line.trim()).matches()) {
                    if (remote != null) return null;
                    remote = current;
                }
            }
            return remote;
        } finally {
            release(listing);
        }
    }

    private void watchCenter(String path) throws IOException, ErrnoException {
        File node = new File(path);
        long inode = Os.stat(path).st_ino;
        Process monitor = launch("-lt", path);
        if (monitor == null) return;
        // A Bluetooth reconnect can reuse the same path while getevent still holds the old node.
        FileObserver deviceRemoval = new FileObserver(node.getParentFile(),
                FileObserver.DELETE | FileObserver.MOVED_FROM) {
            @Override public void onEvent(int event, String name) {
                if (node.getName().equals(name)) monitor.destroy();
            }
        };
        boolean available = false;
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(monitor.getInputStream()))) {
            deviceRemoval.startWatching();
            if (Os.stat(path).st_ino != inode) return;
            // A successful getevent stays open waiting for input. An immediate failure closes its pipe.
            try { Thread.sleep(100); }
            catch (InterruptedException stopped) { return; }
            if (closed || !monitor.isAlive()) return;
            available = true;
            listener.onAvailable(true);
            for (String line; !closed && (line = lines.readLine()) != null; ) {
                Matcher event = CENTER.matcher(line);
                if (!event.matches()) continue;
                long time = Long.parseLong(event.group(1)) * 1000L + Long.parseLong(event.group(2)) / 1000;
                listener.onCenter(event.group(3).equals("DOWN"), time);
            }
        } finally {
            deviceRemoval.stopWatching();
            if (available) listener.onAvailable(false);
            release(monitor);
        }
    }

    private synchronized Process launch(String... options) throws IOException {
        if (closed) return null;
        String[] command = new String[options.length + 1];
        command[0] = "/system/bin/getevent";
        System.arraycopy(options, 0, command, 1, options.length);
        process = new ProcessBuilder(command).redirectErrorStream(true).start();
        return process;
    }

    private synchronized void release(Process owned) {
        owned.destroy();
        if (process == owned) process = null;
    }

    @Override public synchronized void close() {
        closed = true;
        worker.interrupt();
        if (process != null) process.destroy();
    }
}
