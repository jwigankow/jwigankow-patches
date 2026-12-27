package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.indexOfOpcode
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/DualPaneSplitRatioPatch;"
private const val PREF_KEY = "foldable_dual_pane_ratio"
private const val ENTRIES_NAME = "foldable_dual_pane_ratio_entries"
private const val VALUES_NAME = "foldable_dual_pane_ratio_values"
private const val DEFAULT_NAME = "foldable_dual_pane_ratio_default"

internal object PreferencesTabletFragmentFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("tablet_options"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
        string("tablet_mode"),
    ),
)

private object InsetTabletLinearLayoutInitFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/ui/views/insetted/InsetTabletLinearLayout;",
    name = "<init>",
    parameters = listOf("Landroid/content/Context;", "Landroid/util/AttributeSet;"),
)

@Suppress("unused")
val dualPaneSplitRatioPatch = patch(
    name = "Dual-pane split ratio",
    description = "Adds a \"Dual pane split ratio\" option in Tablet settings (40/60, 45/55, 50/50, 55/45, 60/40, or align divider to center crease).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(
            ENTRIES_NAME,
            listOf("40 / 60", "45 / 55", "50 / 50 (Default)", "55 / 45", "60 / 40", "Align divider to center crease"),
        )
        appendStringArrayResource(VALUES_NAME, listOf("40", "45", "50", "55", "60", "crease"))
        appendStringResource(DEFAULT_NAME, "50")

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
            "android:entries" to "@array/$ENTRIES_NAME",
            "android:entryValues" to "@array/$VALUES_NAME",
            "android:title" to "Dual pane split ratio",
            "android:summary" to "%s",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "@string/$DEFAULT_NAME",
        )
        FoldableMenuRegistry.register(
            FoldableSection.TABLET_AND_DUAL_PANE,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_tablet.xml").use { xml ->
            val dualPanePortrait = xml.elementByAttribute("android:key", "tablet_dual_pane_portrait")
            val parent = dualPanePortrait.parent
                ?: throw PatchException("Could not find parent category for tablet_dual_pane_portrait")
            parent.insertChild(
                dualPanePortrait.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        InsetTabletLinearLayoutInitFingerprint.method.apply {
            val afterSuperIdx = indexOfOpcode(Opcode.INVOKE_DIRECT) + 1
            addInstructions(
                afterSuperIdx,
                """
                    invoke-static { p0 }, $EXTENSION_CLASS->applySplitRatio(Landroid/widget/LinearLayout;)V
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
