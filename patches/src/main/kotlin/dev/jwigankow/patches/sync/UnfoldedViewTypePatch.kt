package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/UnfoldedViewTypePatch;"
private const val PREF_KEY = "foldable_view_type"
private const val ENTRIES_NAME = "foldable_view_type_entries"
private const val VALUES_NAME = "foldable_view_type_values"
private const val DEFAULT_NAME = "foldable_view_type_default"

private object PreferencesPostsFragmentFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("post_sort_preference"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
    ),
)

private object UiSingletonGetViewTypeFingerprint : Fingerprint(
    classFingerprint = UiSingletonGetColumnsFingerprint,
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        opcode(Opcode.SGET),
        opcode(Opcode.RETURN, MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val unfoldedViewTypePatch = patch(
    name = "Unfolded view type",
    description = "Adds a \"View type (unfolded)\" option in Posts settings to switch view mode automatically when unfolded.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(
            ENTRIES_NAME,
            listOf("Same as folded", "List", "Compact", "Smaller cards", "Small cards", "Cards", "Slides"),
        )
        appendStringArrayResource(VALUES_NAME, listOf("-1", "0", "1", "2", "3", "4", "5"))
        appendStringResource(DEFAULT_NAME, "-1")

        val prefAttrs = linkedMapOf(
            "android:entries" to "@array/$ENTRIES_NAME",
            "android:entryValues" to "@array/$VALUES_NAME",
            "android:title" to "View type (unfolded)",
            "android:summary" to "%s",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "@string/$DEFAULT_NAME",
        )
        FoldableMenuRegistry.register(
            FoldableSection.FEED_AND_CARDS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_posts.xml").use { xml ->
            val sortPref = xml.elementByAttribute("android:key", "post_sort_preference")
            val parent = sortPref.parent
                ?: throw PatchException("Could not find parent category for post_sort_preference")
            parent.insertChild(
                sortPref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        UiSingletonGetViewTypeFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val returnIdx = instructions.indexOfLast { it.opcode == Opcode.RETURN }
            if (returnIdx < 0) {
                throw PatchException("No return instruction found in UiSingleton getViewType")
            }
            val retReg = (instructions[returnIdx] as OneRegisterInstruction).registerA
            addInstructions(
                returnIdx,
                """
                    invoke-static { v$retReg }, $EXTENSION_CLASS->resolveViewType(I)I
                    move-result v$retReg
                """,
            )
        }

        val findPrefSig = PreferencesPostsFragmentFingerprint.instructionMatches[1]
            .methodReference.toMethodSignature()
        hidePreferenceOnNonFoldables(
            PreferencesPostsFragmentFingerprint.method,
            findPrefSig,
            preferenceSetVisibleSignature(),
            PREF_KEY,
        )
    }
}
