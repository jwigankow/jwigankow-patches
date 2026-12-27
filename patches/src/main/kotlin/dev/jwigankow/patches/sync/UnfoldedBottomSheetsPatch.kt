package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.indexOfMethodCall
import dev.jwigankow.patches.sync.core.indexOfOpcode
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/UnfoldedBottomSheetsPatch;"
private const val WIDTH_PREF_KEY = "foldable_bottom_sheet_width"
private const val ANCHOR_PREF_KEY = "foldable_bottom_sheet_anchor"
private const val ENTRIES_NAME = "foldable_bottom_sheet_width_entries"
private const val VALUES_NAME = "foldable_bottom_sheet_width_values"
private const val DEFAULT_NAME = "foldable_bottom_sheet_width_default"

private object BottomSheetOnShowFingerprint : Fingerprint(
    definingClass = "Ls9/",
    name = "onShow",
    returnType = "V",
    parameters = listOf("Landroid/content/DialogInterface;"),
    filters = listOf(
        methodCall(
            definingClass = "Lt7/",
            returnType = "I",
            parameters = emptyList(),
        ),
        literal(0.8f),
        methodCall(
            definingClass = "Landroid/widget/FrameLayout;",
            name = "requestLayout",
        ),
    ),
)

private object BottomSheetOnViewCreatedFingerprint : Fingerprint(
    definingClass = "Ls9/",
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    filters = listOf(
        methodCall(definingClass = "Lgb/", returnType = "Z", parameters = emptyList()),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
        methodCall(definingClass = "Lgb/", returnType = "Z", parameters = emptyList()),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
        literal(-1.0f),
    ),
)

@Suppress("unused")
val unfoldedBottomSheetsPatch = patch(
    name = "Unfolded bottom sheets",
    description = "Adds unfolded bottom sheet width and tap-side anchoring options in Foldable settings (works with or without Tablet mode).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(
            ENTRIES_NAME,
            listOf("60%", "70%", "80% (Default)", "90%", "100% (Full width)"),
        )
        appendStringArrayResource(VALUES_NAME, listOf("60", "70", "80", "90", "100"))
        appendStringResource(DEFAULT_NAME, "80")

        FoldableMenuRegistry.register(
            FoldableSection.BOTTOM_SHEETS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            linkedMapOf(
                "android:entries" to "@array/$ENTRIES_NAME",
                "android:entryValues" to "@array/$VALUES_NAME",
                "android:title" to "Bottom sheet width (unfolded)",
                "android:summary" to "%s",
                "android:key" to WIDTH_PREF_KEY,
                "android:defaultValue" to "@string/$DEFAULT_NAME",
            ),
        )
        FoldableMenuRegistry.register(
            FoldableSection.BOTTOM_SHEETS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            linkedMapOf(
                "android:title" to "Anchor bottom sheets to tap side (unfolded)",
                "android:summary" to "Anchor bottom sheets to the side you tapped when unfolded",
                "android:key" to ANCHOR_PREF_KEY,
                "android:defaultValue" to "false",
            ),
        )

        registerExtensionInOnCreate(EXTENSION_CLASS)

        // Apply custom unfolded bottom sheet width on every path in s9/f$a.onShow
        // (even when Tablet mode / Foldable display support is off) by hooking right
        // after the post-width-block d4() move-result check.
        BottomSheetOnShowFingerprint.let { match ->
            val windowWidthSig = match.instructionMatches[0].methodReference.toMethodSignature()
            match.method.apply {
                val instructions = implementation!!.instructions
                val widthFactorBits = 0.8f.toRawBits()
                val litIdx = instructions.indexOfFirst { insn ->
                    (insn as? NarrowLiteralInstruction)?.narrowLiteral == widthFactorBits
                }
                if (litIdx < 0) {
                    throw PatchException("0.8f literal not found in BottomSheet onShow")
                }
                val firstReqIdx = indexOfMethodCall(
                    definingClass = "Landroid/widget/FrameLayout;",
                    name = "requestLayout",
                    startIndex = litIdx,
                )
                val frameLayoutReg = (instructions[firstReqIdx] as FiveRegisterInstruction).registerC
                var lastReqIdx = firstReqIdx
                for (i in firstReqIdx + 1 until instructions.size) {
                    val ref = (instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
                    if (ref?.definingClass == "Landroid/widget/FrameLayout;" && ref.name == "requestLayout") {
                        lastReqIdx = i
                    }
                }
                val d4MoveResultIdx = indexOfOpcode(Opcode.MOVE_RESULT, lastReqIdx + 1)

                addInstructions(
                    d4MoveResultIdx + 1,
                    """
                        invoke-static {}, $windowWidthSig
                        move-result t0
                        invoke-static { v$frameLayoutReg, t0 }, $EXTENSION_CLASS->applyBottomSheetWidth(Landroid/widget/FrameLayout;I)Z
                    """,
                )
            }
        }

        // Allow Sync's built-in side-anchoring code in s9/f.o2 to run in unfolded portrait too.
        // Inject at the higher index first so the lower index remains valid.
        BottomSheetOnViewCreatedFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val sentinelBits = (-1.0f).toRawBits()
            val sentinelIdx = instructions.indexOfFirst { insn ->
                (insn as? NarrowLiteralInstruction)?.narrowLiteral == sentinelBits
            }
            if (sentinelIdx < 0) {
                throw PatchException("-1.0f literal not found in BottomSheet onViewCreated")
            }
            val moveResultIndices = mutableListOf<Int>()
            for (i in sentinelIdx - 1 downTo 1) {
                if (instructions[i].opcode == Opcode.MOVE_RESULT) {
                    val prev = instructions[i - 1]
                    val ref = (prev as? ReferenceInstruction)?.reference as? MethodReference
                    if (prev.opcode == Opcode.INVOKE_STATIC &&
                        ref != null &&
                        ref.definingClass.startsWith("Lgb/") &&
                        ref.returnType == "Z" &&
                        ref.parameterTypes.isEmpty()
                    ) {
                        moveResultIndices.add(i)
                        if (moveResultIndices.size == 2) {
                            break
                        }
                    }
                }
            }
            if (moveResultIndices.size < 2) {
                throw PatchException("Expected 2 Lgb/ boolean checks before -1.0f in BottomSheet onViewCreated, found ${moveResultIndices.size}")
            }
            // moveResultIndices is already ordered from higher index to lower index.
            for (moveIdx in moveResultIndices) {
                val reg = (implementation!!.instructions[moveIdx] as OneRegisterInstruction).registerA
                addInstructions(
                    moveIdx + 1,
                    """
                        invoke-static { v$reg }, $EXTENSION_CLASS->overrideAnchorCheck(Z)Z
                        move-result v$reg
                    """,
                )
            }
        }
    }
}
