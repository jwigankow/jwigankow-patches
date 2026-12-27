package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FOLDABLE_STATE_CLASS
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.SETTINGS_CLASS
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/HingeTabletModePatch;"
private const val PREF_KEY = "foldable_dual_pane_unfolded"

private object FoldableHelperEnabledFingerprint : Fingerprint(
    definingClass = "Lgb/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_BOOLEAN,
            definingClass = SETTINGS_CLASS,
            name = "tabletModeFoldable",
            type = "Z",
        ),
    ),
)

private object FoldableHelperIsFoldedFingerprint : Fingerprint(
    classFingerprint = FoldableHelperEnabledFingerprint,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = "this", returnType = "Z"),
        opcode(Opcode.SGET_OBJECT),
        opcode(Opcode.IF_NE),
    ),
    custom = { method, _ ->
        method.implementation?.instructions?.count { it.opcode == Opcode.SGET_OBJECT } == 1
    },
)

private object FoldableHelperIsUnfoldedFingerprint : Fingerprint(
    classFingerprint = FoldableHelperEnabledFingerprint,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = "this", returnType = "Z"),
        opcode(Opcode.SGET_OBJECT),
        opcode(Opcode.IF_EQ),
        opcode(Opcode.SGET_OBJECT),
        opcode(Opcode.IF_NE),
    ),
)

private object TabletHelperDualPaneFingerprint : Fingerprint(
    definingClass = "Lgb/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = "this", returnType = "Z"),
        fieldAccess(
            opcode = Opcode.IGET_BOOLEAN,
            definingClass = SETTINGS_CLASS,
            name = "tabletDualPaneLandscape",
            type = "Z",
        ),
        fieldAccess(
            opcode = Opcode.IGET_BOOLEAN,
            definingClass = SETTINGS_CLASS,
            name = "tabletDualPanePortrait",
            type = "Z",
        ),
    ),
)

@Suppress("unused")
val hingeTabletModePatch = patch(
    name = "Hinge-aware tablet mode",
    description = "Drives Sync's foldable tablet mode with the hinge angle sensor and adds a \"Dual pane (unfolded)\" toggle in Tablet settings.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        FoldableMenuRegistry.register(
            FoldableSection.TABLET_AND_DUAL_PANE,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            linkedMapOf(
                "android:icon" to "@drawable/outline_screen_rotation_24",
                "android:title" to "Foldable display support",
                "android:key" to "tablet_foldable",
                "android:summary" to "Automatically adjust the UI depending on fold state",
                "android:defaultValue" to "false",
            ),
        )

        val prefAttrs = linkedMapOf(
            "android:icon" to "@drawable/outline_dual_pane",
            "android:title" to "Dual pane (unfolded)",
            "android:summary" to "Show comments next to posts when unfolded",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "false",
        )
        FoldableMenuRegistry.register(
            FoldableSection.TABLET_AND_DUAL_PANE,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_tablet.xml").use { xml ->
            val dualPanePortrait = xml.elementByAttribute("android:key", "tablet_dual_pane_portrait")
            val parent = dualPanePortrait.parent
                ?: throw PatchException("Could not find parent category for tablet_dual_pane_portrait")
            parent.insertChild(
                dualPanePortrait.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        val isFoldableEnabledSig = FoldableHelperEnabledFingerprint.originalMethod.let {
            "${it.definingClass}->${it.name}()Z"
        }

        // Drive gb/e.a() (isFolded) from hinge angle on foldables when tablet_foldable is enabled.
        FoldableHelperIsFoldedFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $isFoldableEnabledSig
                move-result t0
                if-nez t0, :check_hinge_folded
                const/4 t0, 0x0
                return t0
                :check_hinge_folded
                invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                move-result t0
                if-eqz t0, :fallback_is_folded
                invoke-static {}, $FOLDABLE_STATE_CLASS->isUnfolded()Z
                move-result t0
                xor-int/lit8 t0, t0, 0x1
                return t0
                :fallback_is_folded
                nop
            """,
        )

        // Drive gb/e.c() (isUnfolded) from hinge angle on foldables when tablet_foldable is enabled.
        FoldableHelperIsUnfoldedFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $isFoldableEnabledSig
                move-result t0
                if-nez t0, :check_hinge_unfolded
                const/4 t0, 0x0
                return t0
                :check_hinge_unfolded
                invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                move-result t0
                if-eqz t0, :fallback_is_unfolded
                invoke-static {}, $FOLDABLE_STATE_CLASS->isUnfolded()Z
                move-result t0
                return t0
                :fallback_is_unfolded
                nop
            """,
        )

        // Enable dual pane when unfolded if the user enabled "Dual pane (unfolded)".
        TabletHelperDualPaneFingerprint.let { match ->
            val isTabletModeSig = match.instructionMatches[0].methodReference.toMethodSignature()
            match.method.addInstructions(
                0,
                """
                    invoke-static {}, $isTabletModeSig
                    move-result t0
                    invoke-static { t0 }, $EXTENSION_CLASS->shouldEnableDualPaneUnfolded(Z)Z
                    move-result t0
                    if-eqz t0, :default_dual_pane
                    const/4 t0, 0x1
                    return t0
                    :default_dual_pane
                    nop
                """,
            )
        }

        val findPrefSig = PreferencesTabletFragmentFingerprint.instructionMatches[1]
            .methodReference.toMethodSignature()
        hidePreferenceOnNonFoldables(
            PreferencesTabletFragmentFingerprint.method,
            findPrefSig,
            preferenceSetVisibleSignature(),
            PREF_KEY,
        )
    }
}
