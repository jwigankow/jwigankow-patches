package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.indexOfOpcode
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/TabletopMediaPatch;"
private const val PREF_KEY = "foldable_tabletop_media"

private object ImageViewerOnViewCreatedFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/ui/fragments/ImageViewerFragment;",
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    filters = listOf(
        string("start_video_position"),
        string("start_video_paused"),
    ),
)

@Suppress("unused")
val tabletopMediaPatch = patch(
    name = "Tabletop media mode",
    description = "Moves media to the top half of the screen when the foldable is half-folded (60°–140°).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        val prefAttrs = linkedMapOf(
            "android:title" to "Tabletop mode for media viewer",
            "android:summary" to "Move media to the top half when half-folded (60°–140°)",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "true",
        )
        FoldableMenuRegistry.register(
            FoldableSection.MEDIA,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_images.xml").use { xml ->
            val autoRotate = xml.elementByAttribute("android:key", "view_auto_rotate")
            val parent = autoRotate.parent
                ?: throw PatchException("Could not find parent category for view_auto_rotate")
            parent.insertChild(
                autoRotate.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncCheckBoxPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        // Insert right after invoke-super(p1, p2) in ImageViewerFragment.onViewCreated.
        ImageViewerOnViewCreatedFingerprint.method.apply {
            addInstruction(
                indexOfOpcode(Opcode.INVOKE_SUPER) + 1,
                "invoke-static { p1 }, $EXTENSION_CLASS->attach(Landroid/view/View;)V",
            )
        }

        hidePreferenceOnNonFoldables(
            PreferencesImagesFragmentFingerprint.method,
            PreferencesImagesFragmentFingerprint.instructionMatches[1].methodReference.toMethodSignature(),
            preferenceSetVisibleSignature(),
            PREF_KEY,
        )
    }
}
