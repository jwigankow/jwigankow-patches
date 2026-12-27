package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.SETTINGS_CLASS
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.hidePreferenceOnNonFoldables
import dev.jwigankow.patches.sync.core.indexOfFieldAccess
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/UnfoldedFontSizePatch;"
private const val PREF_KEY = "foldable_font_size"
private const val ENTRIES_NAME = "foldable_font_size_entries"
private const val VALUES_NAME = "foldable_font_size_values"
private const val DEFAULT_NAME = "foldable_font_size_default"

private object PreferencesGeneralFragmentFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("swipe_sens"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
    ),
)

private object SettingsFontSizeLoadFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/singleton/SettingsSingleton;",
    returnType = SETTINGS_CLASS,
    parameters = listOf("Landroid/content/Context;"),
    filters = listOf(
        string("fontsize_preference"),
        fieldAccess(
            opcode = Opcode.IPUT,
            definingClass = SETTINGS_CLASS,
            name = "fontSize",
            type = "I",
        ),
    ),
)

private object SettingsGetCurrentFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/singleton/SettingsSingleton;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = SETTINGS_CLASS,
    parameters = emptyList(),
    filters = listOf(
        opcode(Opcode.RETURN_OBJECT),
    ),
)

@Suppress("unused")
val unfoldedFontSizePatch = patch(
    name = "Unfolded font size",
    description = "Adds a \"Base font size (unfolded)\" option in General settings for foldable devices.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(
            ENTRIES_NAME,
            listOf("Same as folded", "Smallest", "Smaller", "Small", "Medium", "Large", "Larger", "Largest"),
        )
        appendStringArrayResource(VALUES_NAME, listOf("-1", "0", "1", "2", "3", "4", "5", "6"))
        appendStringResource(DEFAULT_NAME, "-1")

        val prefAttrs = linkedMapOf(
            "android:entries" to "@array/$ENTRIES_NAME",
            "android:entryValues" to "@array/$VALUES_NAME",
            "android:title" to "Base font size (unfolded)",
            "android:summary" to "%s",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "@string/$DEFAULT_NAME",
        )
        FoldableMenuRegistry.register(
            FoldableSection.DISPLAY_AND_TEXT,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_general.xml").use { xml ->
            val fontPref = xml.elementByAttribute("android:key", "fontsize_preference")
            val parent = fontPref.parent
                ?: throw PatchException("Could not find parent category for fontsize_preference")
            parent.insertChild(
                fontPref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        SettingsFontSizeLoadFingerprint.method.apply {
            val putIdx = indexOfFieldAccess(
                Opcode.IPUT,
                SETTINGS_CLASS,
                "fontSize",
                "I",
            )
            val valReg = (implementation!!.instructions[putIdx] as TwoRegisterInstruction).registerA
            addInstructions(
                putIdx,
                """
                    invoke-static { v$valReg }, $EXTENSION_CLASS->onLoadedFontSize(I)I
                    move-result v$valReg
                """,
            )
        }

        SettingsGetCurrentFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val returnIdx = instructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
            if (returnIdx < 0) {
                throw PatchException("No return-object instruction found in SettingsSingleton.x")
            }
            val retReg = (instructions[returnIdx] as OneRegisterInstruction).registerA
            addInstructions(
                returnIdx,
                """
                    invoke-static {}, $EXTENSION_CLASS->needsFontSync()Z
                    move-result t0
                    if-eqz t0, :skip_font_sync
                    if-eqz v$retReg, :skip_font_sync
                    iget t0, v$retReg, $SETTINGS_CLASS->fontSize:I
                    invoke-static { t0 }, $EXTENSION_CLASS->syncFontSize(I)I
                    move-result t0
                    iput t0, v$retReg, $SETTINGS_CLASS->fontSize:I
                    :skip_font_sync
                    nop
                """,
            )
        }

        val findPrefSig = PreferencesGeneralFragmentFingerprint.instructionMatches[1]
            .methodReference.toMethodSignature()
        hidePreferenceOnNonFoldables(
            PreferencesGeneralFragmentFingerprint.method,
            findPrefSig,
            preferenceSetVisibleSignature(),
            PREF_KEY,
        )
    }
}
