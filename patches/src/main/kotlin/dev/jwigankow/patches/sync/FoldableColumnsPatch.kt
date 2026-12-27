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
import dev.jwigankow.patches.sync.core.appendStringResource
import dev.jwigankow.patches.sync.core.foldableCorePatch
import dev.jwigankow.patches.sync.core.indexOfFieldAccess
import dev.jwigankow.patches.sync.core.indexOfMethodCall
import dev.jwigankow.patches.sync.core.indexOfStringConst
import dev.jwigankow.patches.sync.core.preferenceSetVisibleSignature
import dev.jwigankow.patches.sync.core.registerExtensionInOnCreate
import dev.jwigankow.patches.sync.core.toMethodSignature

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/FoldableColumnsPatch;"
private const val PREF_KEY = "post_columns_unfolded"
private const val PORTRAIT_PREF_KEY = "post_columns_portrait"
private const val DEFAULT_COLUMNS = "2"

@Suppress("unused")
val foldableColumnsPatch = patch(
    name = "Foldable columns",
    description = "Adds a \"Columns (unfolded)\" option for Cards view in portrait mode on foldable devices.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringResource(PREF_KEY, DEFAULT_COLUMNS)

        val prefAttrs = linkedMapOf(
            "android:entries" to "@array/columns",
            "android:entryValues" to "@array/columns",
            "android:title" to "Columns (unfolded)",
            "android:summary" to "%s",
            "android:key" to PREF_KEY,
            "android:defaultValue" to "@string/$PREF_KEY",
        )
        FoldableMenuRegistry.register(
            FoldableSection.FEED_AND_CARDS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            prefAttrs,
        )

        resourceXml("res/xml/cat_post_card_view.xml").use { xml ->
            val portraitPref = xml.elementByAttribute("android:key", PORTRAIT_PREF_KEY)
            val parent = portraitPref.parent
                ?: throw PatchException("Could not find parent category for $PORTRAIT_PREF_KEY")
            parent.insertChild(
                portraitPref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                prefAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        // Sync portrait column count whenever Settings loads.
        SettingsLoadFingerprint.method.apply {
            val portraitPutIdx = indexOfFieldAccess(
                Opcode.IPUT,
                SETTINGS_CLASS,
                "postColumnsPortrait",
                "I",
            )
            val valReg = (implementation!!.instructions[portraitPutIdx] as TwoRegisterInstruction).registerA
            addInstructions(
                portraitPutIdx + 1,
                """
                    invoke-static { v$valReg }, $EXTENSION_CLASS->setPortraitColumns(I)V
                """,
            )
        }

        // Override portrait column count when unfolded on foldables.
        UiSingletonGetColumnsFingerprint.method.apply {
            val portraitGetIdx = indexOfFieldAccess(
                Opcode.IGET,
                SETTINGS_CLASS,
                "postColumnsPortrait",
                "I",
            )
            addInstructions(
                portraitGetIdx,
                """
                    invoke-static {}, $EXTENSION_CLASS->shouldUseUnfoldedColumns()Z
                    move-result t0
                    if-eqz t0, :use_portrait
                    invoke-static {}, $EXTENSION_CLASS->getUnfoldedColumns()I
                    move-result t0
                    if-lez t0, :use_portrait
                    return t0
                    :use_portrait
                    nop
                """,
            )
        }

        val setVisibleMethod = preferenceSetVisibleSignature()
        val refreshPreviewMethod =
            CardViewColumnsPortraitChangeFingerprint.instructionMatches[1].methodReference.toMethodSignature()
        val getKeyMethodName =
            SyncListPreferenceBindFingerprint.instructionMatches[0].methodReference.name

        // Wire up or hide the preference in PreferencesPostCardViewFragment.C3.
        CardViewPreferencesFingerprint.let { match ->
            val findPrefRef = match.instructionMatches[1].methodReference
            val listenerClassType =
                match.instructionMatches[3].getInstruction<ReferenceInstruction>().reference as TypeReference
            val listenerInitRef = match.instructionMatches[4].methodReference
            val setListenerRef = match.instructionMatches[5].methodReference

            match.method.apply {
                val strIdx = indexOfStringConst(PORTRAIT_PREF_KEY)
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
                        if-eqz t0, :skip_unfolded_pref
                        invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                        move-result t1
                        if-eqz t1, :hide_unfolded_pref
                        new-instance t1, ${listenerClassType.type}
                        invoke-direct { t1, p0 }, ${listenerInitRef.toMethodSignature()}
                        invoke-virtual { t0, t1 }, ${setListenerRef.toMethodSignature()}
                        goto :skip_unfolded_pref
                        :hide_unfolded_pref
                        const/4 t1, 0x0
                        invoke-virtual { t0, t1 }, $setVisibleMethod
                        :skip_unfolded_pref
                        nop
                    """,
                )
            }
        }

        // Handle changes to post_columns_unfolded and track portrait updates in ra/m.x4.
        CardViewColumnsPortraitChangeFingerprint.method.addInstructions(
            0,
            """
                invoke-virtual { p1 }, Landroidx/preference/Preference;->$getKeyMethodName()Ljava/lang/String;
                move-result-object t0
                const-string t1, "$PREF_KEY"
                invoke-virtual { t1, t0 }, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result t0
                if-eqz t0, :portrait_pref
                invoke-static { p2 }, $EXTENSION_CLASS->onUnfoldedColumnsChanged(Ljava/lang/Object;)I
                invoke-virtual { p0 }, $refreshPreviewMethod
                move-result t0
                return t0
                :portrait_pref
                invoke-static { p2 }, $EXTENSION_CLASS->onPortraitColumnsChanged(Ljava/lang/Object;)V
            """,
        )
    }
}
