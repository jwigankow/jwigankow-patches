package dev.jwigankow.patches.extension.creators;

import android.annotation.SuppressLint;
import android.net.ConnectivityManager;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import java.util.Map;

/**
 * Tracks whether a Sony camera is currently connected over Bluetooth and gates
 * location-related operations accordingly.
 */
@SuppressWarnings({"unused", "deprecation"})
public final class BluetoothLocationGate {

    private static volatile boolean sBluetoothCameraConnected = false;
    private static volatile boolean sLocationLoaderActive = false;

    private static ConnectivityManager sConnectivityManager;
    private static NetworkRequest sWifiNetworkRequest;
    private static ConnectivityManager.NetworkCallback sWifiNetworkCallback;
    private static Map<?, ?> sNetwork2SsidMap;
    private static boolean sWifiCallbackRegistered = false;

    private BluetoothLocationGate() {}

    public static boolean isBluetoothCameraConnected() {
        return sBluetoothCameraConnected;
    }

    public static boolean onConnectionStatusChanged(Object status) {
        boolean connected = status != null && "Connected".equals(status.toString());
        sBluetoothCameraConnected = connected;
        synchronized (BluetoothLocationGate.class) {
            updateWifiCallbackLocked(connected);
        }
        return connected;
    }

    public static synchronized void registerWifiNetworkObserver(
            ConnectivityManager cm,
            NetworkRequest request,
            ConnectivityManager.NetworkCallback callback,
            Map<?, ?> network2SsidMap) {
        if (sWifiCallbackRegistered && sConnectivityManager != null && sWifiNetworkCallback != null) {
            try {
                sConnectivityManager.unregisterNetworkCallback(sWifiNetworkCallback);
            } catch (Throwable ignored) {
                // Ignore if already unregistered by the system.
            }
            sWifiCallbackRegistered = false;
        }
        sConnectivityManager = cm;
        sWifiNetworkRequest = request;
        sWifiNetworkCallback = callback;
        sNetwork2SsidMap = network2SsidMap;
        updateWifiCallbackLocked(sBluetoothCameraConnected);
    }

    @SuppressLint("MissingPermission")
    private static void updateWifiCallbackLocked(boolean connected) {
        if (sConnectivityManager == null || sWifiNetworkRequest == null || sWifiNetworkCallback == null) {
            return;
        }
        if (connected) {
            if (!sWifiCallbackRegistered) {
                try {
                    sConnectivityManager.registerNetworkCallback(sWifiNetworkRequest, sWifiNetworkCallback);
                    sWifiCallbackRegistered = true;
                } catch (Throwable ignored) {
                    // Leave unregistered if registration fails.
                }
            }
        } else {
            if (sWifiCallbackRegistered) {
                try {
                    sConnectivityManager.unregisterNetworkCallback(sWifiNetworkCallback);
                } catch (Throwable ignored) {
                    // Ignore if already unregistered by the system.
                }
                sWifiCallbackRegistered = false;
            }
            if (sNetwork2SsidMap != null) {
                synchronized (sNetwork2SsidMap) {
                    sNetwork2SsidMap.clear();
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    public static WifiInfo getConnectionInfoIfConnected(WifiManager wifiManager) {
        if (!sBluetoothCameraConnected || wifiManager == null) {
            return null;
        }
        return wifiManager.getConnectionInfo();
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
