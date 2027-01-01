package dev.jwigankow.patches.creators

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.jwigankow.patches.shared.Constants

private const val GETUI_DIM_CLASS = "Lcom/getui/gtc/dim/c/a;"

private val GETUI_LOCATION_METHODS = setOf(
    "getLastKnownLocation",
    "getScanResults",
    "getConnectionInfo",
    "getCellLocation",
    "getAllCellInfo",
)

@Suppress("unused")
val bluetoothLocationPatch = bytecodePatch(
    name = "Bluetooth-only location access",
    description = "Restricts location access and location-gated Wi-Fi/cell queries to when a camera is actively connected via Bluetooth, and stops location polling on disconnect.",
) {
    compatibleWith(Constants.COMPATIBILITY_CREATORS)
    extendWith("extensions/creators.mpe")

    execute {
        // 1. Track Bluetooth camera connection state and stop active location polling on disconnect.
        BluetoothSetConnectionStatusFingerprint.method.addInstructions(
            0,
            """
                invoke-static { p1 }, $BT_LOCATION_GATE_CLASS->onConnectionStatusChanged(Ljava/lang/Object;)Z
                move-result t0
                if-nez t0, :bt_loc_connected
                invoke-static {}, Ljp/co/sony/ips/portalapp/bluetooth/BluetoothAppUtil;->stopLocationReceiverManager()V
                invoke-static {}, $BT_LOCATION_GATE_CLASS->consumeLocationLoaderActive()Z
                move-result t0
                if-eqz t0, :bt_loc_connected
                invoke-static {}, Ljp/co/sony/ips/portalapp/ptp/remotecontrol/property/location/LocationInfoLoader;->getInstance()Ljp/co/sony/ips/portalapp/ptp/remotecontrol/property/location/LocationInfoLoader;
                move-result-object t0
                invoke-virtual { t0 }, Ljp/co/sony/ips/portalapp/ptp/remotecontrol/property/location/LocationInfoLoader;->stop()V
                :bt_loc_connected
                nop
            """,
        )

        // 2. Guard BluetoothAppUtil.startLocationReceiverManager before synchronized monitor-enter.
        BluetoothStartLocationReceiverFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_bt_loc_mgr
                return-void
                :allow_bt_loc_mgr
                nop
            """,
        )

        // 3. Guard both FusedLocationReceiver.start and LegacyLocationReceiver.start.
        FusedLocationStartFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_fused_loc_start
                return-void
                :allow_fused_loc_start
                nop
            """,
        )
        LegacyLocationStartFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_legacy_loc_start
                return-void
                :allow_legacy_loc_start
                nop
            """,
        )

        // 4. Guard LocationInfoLoader.start and mark it active so disconnect stops it.
        LocationInfoLoaderStartFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_loc_loader_start
                return-void
                :allow_loc_loader_start
                invoke-static {}, $BT_LOCATION_GATE_CLASS->markLocationLoaderActive()V
            """,
        )

        // 5. Guard periodic getLastLocation() timer ticks.
        LocationInfoLoaderTimerRunFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_loc_timer_run
                return-void
                :allow_loc_timer_run
                nop
            """,
        )

        // 6. Guard background Wi-Fi scan result reads.
        ConnectionObserverNotifyScanFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_conn_obs_notify
                return-void
                :allow_conn_obs_notify
                nop
            """,
        )

        // 7. Gate the location-permission check in ConnectionObserver.initialize so
        // WifiManager.getScanResults() is skipped on app startup unless BT camera is connected.
        ConnectionObserverInitializeFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val checkIdx = instructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.INVOKE_STATIC) return@indexOfFirst false
                val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                    ?: return@indexOfFirst false
                ref.definingClass == "Landroidx/core/content/ContextCompat;" &&
                    ref.name == "checkSelfPermission" &&
                    ref.returnType == "I"
            }
            if (checkIdx < 0 || checkIdx + 1 >= instructions.size) {
                throw PatchException("Could not find ContextCompat.checkSelfPermission call in ConnectionObserver.initialize")
            }
            val moveResult = instructions[checkIdx + 1]
            if (moveResult.opcode != Opcode.MOVE_RESULT) {
                throw PatchException("Expected move-result after checkSelfPermission in ConnectionObserver.initialize")
            }
            val permReg = regName(this, (moveResult as OneRegisterInstruction).registerA)
            addInstructions(
                checkIdx + 2,
                """
                    invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                    move-result t0
                    if-nez t0, :allow_conn_obs_scan
                    const/4 $permReg, -0x1
                    :allow_conn_obs_scan
                    nop
                """,
            )

            // Defer FLAG_INCLUDE_LOCATION_INFO NetworkCallback registration until a BT camera connects.
            val updatedInstructions = implementation!!.instructions.toList()
            val regCbIdx = updatedInstructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.INVOKE_VIRTUAL) return@indexOfFirst false
                val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                    ?: return@indexOfFirst false
                ref.definingClass == "Landroid/net/ConnectivityManager;" &&
                    ref.name == "registerNetworkCallback" &&
                    ref.parameterTypes == listOf(
                        "Landroid/net/NetworkRequest;",
                        "Landroid/net/ConnectivityManager\$NetworkCallback;",
                    )
            }
            if (regCbIdx < 0) {
                throw PatchException("Could not find ConnectivityManager.registerNetworkCallback call in ConnectionObserver.initialize")
            }
            val invoke = updatedInstructions[regCbIdx] as FiveRegisterInstruction
            val cmReg = regName(this, invoke.registerC)
            val reqReg = regName(this, invoke.registerD)
            val cbReg = regName(this, invoke.registerE)
            addInstructions(
                regCbIdx,
                """
                    sget-object t0, Ljp/co/sony/ips/portalapp/wificonnection/ConnectionObserver;->mNetwork2SsidMap:Ljava/util/LinkedHashMap;
                    invoke-static { $cmReg, $reqReg, $cbReg, t0 }, $BT_LOCATION_GATE_CLASS->registerWifiNetworkObserver(Landroid/net/ConnectivityManager;Landroid/net/NetworkRequest;Landroid/net/ConnectivityManager${'$'}NetworkCallback;Ljava/util/Map;)V
                """,
            )
            removeInstruction(regCbIdx + 2)
        }

        // 8. Optional guard for GeTui DIM SDK location/Wi-Fi/cell getters.
        if (classDefByOrNull(GETUI_DIM_CLASS) != null) {
            val dimClass = mutableClassDefBy(GETUI_DIM_CLASS)
            dimClass.methods
                .filter { method ->
                    AccessFlags.STATIC.isSet(method.accessFlags) &&
                        method.returnType.startsWith("L") &&
                        method.implementation?.instructions?.any { instr ->
                            val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                            ref != null && ref.name in GETUI_LOCATION_METHODS
                        } == true
                }
                .forEach { method ->
                    method.addInstructions(
                        0,
                        """
                            invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                            move-result t0
                            if-nez t0, :allow_getui_loc
                            const/4 t0, 0x0
                            return-object t0
                            :allow_getui_loc
                            nop
                        """,
                    )
                }
        }

        // 9. Gate WifiUtil.requestActiveNetworkSsid (registers a NetworkCallback with FLAG_INCLUDE_LOCATION_INFO).
        WifiUtilRequestActiveSsidFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_req_active_ssid
                const-string t0, ""
                invoke-interface { p0, t0 }, Lkotlin/jvm/functions/Function1;->invoke(Ljava/lang/Object;)Ljava/lang/Object;
                return-void
                :allow_req_active_ssid
                nop
            """,
        )

        // 10. Gate ProTSimpleDifferenceTransferStatusController.updateSignalLevelIndication (calls WifiManager.getConnectionInfo).
        ProTUpdateSignalLevelFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $BT_LOCATION_GATE_CLASS->isBluetoothCameraConnected()Z
                move-result t0
                if-nez t0, :allow_prot_wifi_signal
                return-void
                :allow_prot_wifi_signal
                nop
            """,
        )

        // 11. Optional guard for ZhuoXin SDK WifiManager.getConnectionInfo() calls.
        val zxTargetClasses = mutableListOf<String>()
        classDefForEach { classDef ->
            if (!classDef.type.startsWith("Lcom/zx/")) return@classDefForEach
            val hasGetConnectionInfo = classDef.methods.any { method ->
                method.implementation?.instructions?.any { instr ->
                    if (instr.opcode != Opcode.INVOKE_VIRTUAL) return@any false
                    val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                        ?: return@any false
                    ref.definingClass == "Landroid/net/wifi/WifiManager;" &&
                        ref.name == "getConnectionInfo" &&
                        ref.returnType == "Landroid/net/wifi/WifiInfo;" &&
                        ref.parameterTypes.isEmpty()
                } == true
            }
            if (hasGetConnectionInfo) {
                zxTargetClasses.add(classDef.type)
            }
        }
        zxTargetClasses.forEach { classType ->
            val zxClass = mutableClassDefBy(classType)
            zxClass.methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList() ?: return@forEach
                val matchIndices = instructions.indices.filter { idx ->
                    val instr = instructions[idx]
                    if (instr.opcode != Opcode.INVOKE_VIRTUAL) return@filter false
                    val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                        ?: return@filter false
                    ref.definingClass == "Landroid/net/wifi/WifiManager;" &&
                        ref.name == "getConnectionInfo" &&
                        ref.returnType == "Landroid/net/wifi/WifiInfo;" &&
                        ref.parameterTypes.isEmpty()
                }
                matchIndices.asReversed().forEach { idx ->
                    val wifiReg = regName(method, (instructions[idx] as FiveRegisterInstruction).registerC)
                    method.replaceInstruction(
                        idx,
                        "invoke-static { $wifiReg }, $BT_LOCATION_GATE_CLASS->getConnectionInfoIfConnected(Landroid/net/wifi/WifiManager;)Landroid/net/wifi/WifiInfo;",
                    )
                }
            }
        }
    }
}
