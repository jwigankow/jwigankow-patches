package dev.jwigankow.patches.creators

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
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
    }
}
