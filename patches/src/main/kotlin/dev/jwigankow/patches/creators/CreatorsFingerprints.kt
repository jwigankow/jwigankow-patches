package dev.jwigankow.patches.creators

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags

internal const val BT_LOCATION_GATE_CLASS =
    "Ldev/jwigankow/patches/extension/creators/BluetoothLocationGate;"

internal fun regName(method: MutableMethod, reg: Int): String {
    val paramRegs = method.parameterTypes.sumOf {
        if (it == "J" || it == "D") 2L else 1L
    }.toInt() + if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
    val localCount = method.implementation!!.registerCount - paramRegs
    return if (reg >= localCount) "p${reg - localCount}" else "v$reg"
}

// --- Bluetooth-only location access fingerprints ---

internal val BluetoothSetConnectionStatusFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Ljp/co/sony/ips/portalapp/bluetooth/continuous/EnumBluetoothContinuousConnectionStatus;",
    ),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/bluetooth/continuous/BluetoothAppStateManager;" &&
            method.name == "setContinuousConnectionStatus"
    },
)

internal val BluetoothStartLocationReceiverFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("Ljp/co/sony/ips/portalapp/btconnection/BluetoothLeDevice;"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/bluetooth/BluetoothAppUtil;" &&
            method.name == "startLocationReceiverManager"
    },
)

internal val FusedLocationStartFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("Ljp/co/sony/ips/portalapp/location/ILocationReceiverCallback;"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/location/FusedLocationReceiver;" &&
            method.name == "start"
    },
)

internal val LegacyLocationStartFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("Ljp/co/sony/ips/portalapp/location/ILocationReceiverCallback;"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/location/LegacyLocationReceiver;" &&
            method.name == "start"
    },
)

internal val LocationInfoLoaderStartFingerprint = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/ptp/remotecontrol/property/location/LocationInfoLoader;" &&
            method.name == "start"
    },
)

internal val LocationInfoLoaderTimerRunFingerprint = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/ptp/remotecontrol/property/location/LocationInfoLoader\$getLocationInfoTimerTask;" &&
            method.name == "run"
    },
)

internal val ConnectionObserverInitializeFingerprint = Fingerprint(
    returnType = "V",
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/wificonnection/ConnectionObserver;" &&
            method.name == "initialize"
    },
)

internal val ConnectionObserverNotifyScanFingerprint = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/wificonnection/ConnectionObserver;" &&
            method.name == "access\$notifyScanResultsAvailable"
    },
)

internal val WifiUtilRequestActiveSsidFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("Lkotlin/jvm/functions/Function1;"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/wificonnection/WifiUtil;" &&
            method.name == "requestActiveNetworkSsid"
    },
)

internal val ProTUpdateSignalLevelFingerprint = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/toppage/devicetab/controller/ProTSimpleDifferenceTransferStatusController;" &&
            method.name == "updateSignalLevelIndication"
    },
)

// --- HEIF image transfer fingerprints ---

internal val PtpPullItemCanCopyFingerprint = Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/transfer/ptp/PtpPullItem;" &&
            method.name == "canCopy"
    },
)

internal val PtpPullFileToTransferCanCopyFingerprint = Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/transfer/ptp/PtpPullFileToTransfer;" &&
            method.name == "canCopy"
    },
)

internal val PtpPushItemCanCopyFingerprint = Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/transfer/ptp/PtpPushItem;" &&
            method.name == "canCopy"
    },
)

internal val MtpItemCanCopyFingerprint = Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/mtp/mtpobject/MtpItem;" &&
            method.name == "canCopy"
    },
)

internal val CopyPrepareDownloadContentFingerprint = Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/mtp/Copy\$CopyContentRunnable;" &&
            method.name == "prepareDownloadContent"
    },
)

internal val MtpObjectDownloaderProgressFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("J", "[B", "J", "J"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/mtp/browse/MtpObjectDownloader;" &&
            method.name == "onProgressChanged"
    },
)

internal val PostviewDownloaderSucceededFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
    custom = { method, classDef ->
        classDef.type == "Ljp/co/sony/ips/portalapp/camera/ptpip/postview/PostviewDownloader;" &&
            method.name == "onSucceeded"
    },
)
