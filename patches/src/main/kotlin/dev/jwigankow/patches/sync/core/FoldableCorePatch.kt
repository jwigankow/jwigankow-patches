package dev.jwigankow.patches.sync.core

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal val foldableCorePatch = patch {
    extendWith("extensions/sync.mpe")

    execute {
        // Initialize hinge-angle sensor monitoring and Activity lifecycle tracking.
        RedditApplicationOnCreateFingerprint.method.apply {
            addInstruction(
                indexOfOpcode(Opcode.INVOKE_SUPER) + 1,
                "invoke-static { p0 }, $FOLDABLE_STATE_CLASS->init(Landroid/app/Application;)V",
            )
        }

        // Notify foldable extension modules whenever Sync loads SharedPreferences.
        SettingsLoadFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val landscapePutIdx = indexOfFieldAccess(
                Opcode.IPUT,
                SETTINGS_CLASS,
                "postColumnsLandscape",
                "I",
            )
            var getStringIdx = -1
            for (i in landscapePutIdx - 1 downTo 0) {
                val ref = (instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
                if (ref?.definingClass == "Landroid/content/SharedPreferences;" && ref.name == "getString") {
                    getStringIdx = i
                    break
                }
            }
            if (getStringIdx < 0) {
                throw PatchException("SharedPreferences.getString not found before postColumnsLandscape iput")
            }
            val prefsReg = (instructions[getStringIdx] as FiveRegisterInstruction).registerC

            addInstruction(
                landscapePutIdx + 1,
                "invoke-static { v$prefsReg }, $FOLDABLE_STATE_CLASS->onSettingsLoaded(Landroid/content/SharedPreferences;)V",
            )
        }

        // Mix registered foldable preferences into Settings.getHash(boolean) so Sync
        // automatically recreates activities when any foldable setting changes.
        SettingsGetHashFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val returnIdx = instructions.indexOfLast { it.opcode == Opcode.RETURN }
            if (returnIdx < 0) {
                throw PatchException("No return instruction found in Settings.getHash")
            }
            val retReg = (instructions[returnIdx] as OneRegisterInstruction).registerA

            addInstructions(
                returnIdx,
                """
                    invoke-static { v$retReg }, $FOLDABLE_STATE_CLASS->mixSettingsHash(I)I
                    move-result v$retReg
                """,
            )
        }

        // Exclude foldable preferences from settings search on non-foldable devices.
        SearchPreferencesFilterFingerprint.method.addInstructions(
            0,
            """
                invoke-static { p1 }, $FOLDABLE_STATE_CLASS->shouldIncludePreferenceInSearch(Ljava/lang/String;)Z
                move-result t0
                if-nez t0, :continue_search_filter
                const/4 t0, 0x0
                return t0
                :continue_search_filter
                nop
            """,
        )
    }
}
