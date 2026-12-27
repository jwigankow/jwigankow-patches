package dev.jwigankow.patches.sync

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.FOLDABLE_STATE_CLASS
import dev.jwigankow.patches.sync.core.FoldableMenuRegistry
import dev.jwigankow.patches.sync.core.FoldableSection
import dev.jwigankow.patches.sync.core.SETTINGS_CLASS
import dev.jwigankow.patches.sync.core.SettingsLoadFingerprint
import dev.jwigankow.patches.sync.core.SyncListPreferenceBindFingerprint
import dev.jwigankow.patches.sync.core.appendStringArrayResource
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.indexOfFieldAccess
import dev.jwigankow.patches.sync.core.indexOfMethodCall
import dev.jwigankow.patches.sync.core.indexOfStringConst
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/UnfoldedLandscapeColumnsPatch;"
private const val PREF_KEY = "foldable_columns_landscape"
private const val ENTRIES_NAME = "foldable_columns_landscape_entries"
private const val VALUES_NAME = "foldable_columns_landscape_values"
private const val DEFAULT_NAME = "foldable_columns_landscape_default"

@Suppress("unused")
val unfoldedLandscapeColumnsPatch = patch(
    name = "Unfolded landscape columns",
    description = "Adds a \"Columns (unfolded landscape)\" option for Cards view on foldable devices.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(ENTRIES_NAME, listOf("Same as landscape", "1", "2", "3", "4", "5"))
        appendStringArrayResource(VALUES_NAME, listOf("0", "1", "2", "3", "4", "5"))
        appendStringResource(DEFAULT_NAME, "0")

        val prefAttrs = linkedMapOf(
            "android:entries" to "@array/$ENTRIES_NAME",
            "android:entryValues" to "@array/$VALUES_NAME",
            "android:title" to "Columns (unfolded landscape)",
            "android:summary" to "%s",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "@string/$DEFAULT_NAME",
        )
        FoldableMenuRegistry.register(
            FoldableSection.FEED_AND_CARDS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_post_card_view.xml").use { xml ->
            val landscapePref = xml.elementByAttribute("android:key", "post_columns_landscape")
            val parent = landscapePref.parent
                ?: throw PatchException("Could not find parent category for post_columns_landscape")
            parent.insertChild(
                landscapePref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        // Sync default landscape column count whenever Settings loads.
        SettingsLoadFingerprint.method.apply {
            val landscapePutIdx = indexOfFieldAccess(
                Opcode.IPUT,
                SETTINGS_CLASS,
                "postColumnsLandscape",
                "I",
            )
            val valReg = (implementation!!.instructions[landscapePutIdx] as TwoRegisterInstruction).registerA
            addInstructions(
                landscapePutIdx + 1,
                """
                    invoke-static { v$valReg }, $EXTENSION_CLASS->setLandscapeColumns(I)V
                """,
            )
        }

        // Override landscape column count when unfolded on foldables.
        UiSingletonGetColumnsFingerprint.method.apply {
            val landscapeGetIdx = indexOfFieldAccess(
                Opcode.IGET,
                SETTINGS_CLASS,
                "postColumnsLandscape",
                "I",
            )
            val destReg = (implementation!!.instructions[landscapeGetIdx] as TwoRegisterInstruction).registerA
            addInstructions(
                landscapeGetIdx + 1,
                """
                    invoke-static { v$destReg }, $EXTENSION_CLASS->getLandscapeColumns(I)I
                    move-result v$destReg
                """,
            )
        }

        val setVisibleMethod = preferenceSetVisibleSignature()
        val refreshPreviewMethod =
            CardViewColumnsLandscapeChangeFingerprint.instructionMatches[1].methodReference.toMethodSignature()
        val getKeyMethodName =
            SyncListPreferenceBindFingerprint.instructionMatches[0].methodReference.name

        CardViewLandscapePreferencesFingerprint.let { match ->
            val findPrefRef = match.instructionMatches[1].methodReference
            val listenerClassType =
                match.instructionMatches[3].getInstruction<ReferenceInstruction>().reference as TypeReference
            val listenerInitRef = match.instructionMatches[4].methodReference
            val setListenerRef = match.instructionMatches[5].methodReference

            match.method.apply {
                val strIdx = indexOfStringConst("post_columns_landscape")
                val setListenerIdx = indexOfMethodCall(
                    definingClass = "Landroidx/preference/Preference;",
                    returnType = "V",
                    startIndex = strIdx,
                )
                addInstructions(
                    setListenerIdx + 1,
                    """
                        const-string t0, "$PREF_KEY"
                        invoke-virtual { p0, t0 }, ${findPrefRef.toMethodSignature()}
                        move-result-object t0
                        if-eqz t0, :skip_unfolded_land_pref
                        invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                        move-result t1
                        if-eqz t1, :hide_unfolded_land_pref
                        new-instance t1, ${listenerClassType.type}
                        invoke-direct { t1, p0 }, ${listenerInitRef.toMethodSignature()}
                        invoke-virtual { t0, t1 }, ${setListenerRef.toMethodSignature()}
                        goto :skip_unfolded_land_pref
                        :hide_unfolded_land_pref
                        const/4 t1, 0x0
                        invoke-virtual { t0, t1 }, $setVisibleMethod
                        :skip_unfolded_land_pref
                        nop
                    """,
                )
            }
        }

        CardViewColumnsLandscapeChangeFingerprint.method.addInstructions(
            0,
            """
                invoke-virtual { p1 }, Landroidx/preference/Preference;->$getKeyMethodName()Ljava/lang/String;
                move-result-object t0
                const-string t1, "$PREF_KEY"
                invoke-virtual { t1, t0 }, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result t0
                if-eqz t0, :landscape_pref
                invoke-static { p2 }, $EXTENSION_CLASS->onUnfoldedLandscapeColumnsChanged(Ljava/lang/Object;)V
                invoke-virtual { p0 }, $refreshPreviewMethod
                move-result t0
                return t0
                :landscape_pref
                invoke-static { p2 }, $EXTENSION_CLASS->onLandscapeColumnsChanged(Ljava/lang/Object;)V
            """,
        )
    }
}
