package dev.jwigankow.patches.extension.creators;

/**
 * Tracks whether a Sony camera is currently connected over Bluetooth and gates
 * location-related operations accordingly.
 */
@SuppressWarnings("unused")
public final class BluetoothLocationGate {

    private static volatile boolean sBluetoothCameraConnected = false;
    private static volatile boolean sLocationLoaderActive = false;

    private BluetoothLocationGate() {}

    public static boolean isBluetoothCameraConnected() {
        return sBluetoothCameraConnected;
    }

    public static boolean onConnectionStatusChanged(Object status) {
        boolean connected = status != null && "Connected".equals(status.toString());
        sBluetoothCameraConnected = connected;
        return connected;
    }

    public static void markLocationLoaderActive() {
        sLocationLoaderActive = true;
    }

    public static boolean consumeLocationLoaderActive() {
        if (sLocationLoaderActive) {
            sLocationLoaderActive = false;
            return true;
        }
        return false;
    }
}
