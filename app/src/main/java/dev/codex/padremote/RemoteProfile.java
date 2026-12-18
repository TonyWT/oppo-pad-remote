package dev.codex.padremote;

import android.view.InputDevice;

/** Hardware identity and Linux scan codes for the tested Chromecast remote. */
final class RemoteProfile {
    static final String DEVICE_NAME = "Chromecast Remote";
    private static final int VENDOR_ID = 0x18d1;
    private static final int PRODUCT_ID = 0x9450;

    static final int UP = 103;
    static final int DOWN = 108;
    static final int LEFT = 105;
    static final int RIGHT = 106;
    static final int CENTER = 353;
    static final int BACK = 158;
    static final int HOME = 172;
    static final int INPUT_SOURCE = 377;
    static final int YOUTUBE = 588;
    static final int NETFLIX = 589;

    private RemoteProfile() {}

    static boolean matches(InputDevice device) {
        return device != null && device.getVendorId() == VENDOR_ID && device.getProductId() == PRODUCT_ID;
    }
}
