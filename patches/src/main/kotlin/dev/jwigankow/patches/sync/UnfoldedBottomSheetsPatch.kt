package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.indexOfMethodCall
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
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
    description = "Adds unfolded bottom sheet width and tap-side anchoring options in Tablet settings.",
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

        resourceXml("res/xml/cat_tablet.xml").use { xml ->
            val foldablePref = xml.elementByAttribute("android:key", "tablet_foldable")
            val parent = foldablePref.parent
                ?: throw PatchException("Could not find parent category for tablet_foldable")
            parent.insertChild(
                foldablePref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                setAttribute("android:entries", "@array/$ENTRIES_NAME")
                setAttribute("android:entryValues", "@array/$VALUES_NAME")
                setAttribute("android:title", "Bottom sheet width (unfolded)")
                setAttribute("android:key", WIDTH_PREF_KEY)
                setAttribute("android:defaultValue", "@string/$DEFAULT_NAME")
            }
            parent.insertChild(
                foldablePref.index + 2,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            ) {
                setAttribute("android:title", "Anchor bottom sheets to tap side (unfolded)")
                setAttribute("android:key", ANCHOR_PREF_KEY)
                setAttribute("android:defaultValue", "false")
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        // Override the hardcoded 0.8f unfolded bottom sheet width in s9/f$a.onShow.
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
                val reqIdx = indexOfMethodCall(
                    definingClass = "Landroid/widget/FrameLayout;",
                    name = "requestLayout",
                    startIndex = litIdx,
                )
                val frameLayoutReg = (instructions[reqIdx] as FiveRegisterInstruction).registerC

                addInstructions(
                    reqIdx + 1,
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

        val findPrefSig = PreferencesTabletFragmentFingerprint.instructionMatches[1]
            .methodReference.toMethodSignature()
        val setVisibleSig = preferenceSetVisibleSignature()
        hidePreferenceOnNonFoldables(
            PreferencesTabletFragmentFingerprint.method,
            findPrefSig,
            setVisibleSig,
            WIDTH_PREF_KEY,
        )
        hidePreferenceOnNonFoldables(
            PreferencesTabletFragmentFingerprint.method,
            findPrefSig,
            setVisibleSig,
            ANCHOR_PREF_KEY,
        )
    }
}
