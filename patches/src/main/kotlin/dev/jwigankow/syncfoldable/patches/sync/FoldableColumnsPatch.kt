package dev.jwigankow.syncfoldable.patches.sync

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import dev.jwigankow.syncfoldable.patches.shared.Constants.COMPATIBILITY_SYNC

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/syncfoldable/extension/FoldableColumnsPatch;"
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

    extendWith("extensions/sync-foldable.mpe")

    execute {
        // 1. Add default string resource and preference entry in cat_post_card_view.xml.
        resourceXml("res/values/strings.xml", copy = false).use { strings ->
            strings.root.appendChild("string") {
                setAttribute("name", PREF_KEY)
                text = DEFAULT_COLUMNS
            }
        }

        resourceXml("res/xml/cat_post_card_view.xml").use { xml ->
            val portraitPref = xml.elementByAttribute("android:key", PORTRAIT_PREF_KEY)
            val parent = portraitPref.parent
                ?: throw PatchException("Could not find parent category for $PORTRAIT_PREF_KEY")
            parent.insertChild(
                portraitPref.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                setAttribute("android:entries", "@array/columns")
                setAttribute("android:entryValues", "@array/columns")
                setAttribute("android:title", "Columns (unfolded)")
                setAttribute("android:key", PREF_KEY)
                setAttribute("android:defaultValue", "@string/$PREF_KEY")
            }
        }

        // 2. Add public int postColumnsUnfolded field to SettingsSingleton$Settings so Settings.getHash()
        //    automatically detects changes and recreates the activity on resume.
        mutableClassDefBy(SETTINGS_CLASS).fields.add(
            ImmutableField(
                SETTINGS_CLASS,
                "postColumnsUnfolded",
                "I",
                AccessFlags.PUBLIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )

        // 3. Initialize hinge-angle sensor monitoring in RedditApplication.onCreate().
        RedditApplicationOnCreateFingerprint.method.addInstruction(
            1,
            "invoke-static { p0 }, $EXTENSION_CLASS->init(Landroid/app/Application;)V",
        )

        // 4. Load post_columns_unfolded in SettingsSingleton.p(Context).
        SettingsLoadFingerprint.let { match ->
            val getStringMatch = match.instructionMatches[3]
            val landscapePutMatch = match.instructionMatches[4]
            val prefsReg = getStringMatch.getInstruction<FiveRegisterInstruction>().registerC
            val settingsReg = landscapePutMatch.getInstruction<TwoRegisterInstruction>().registerB

            match.method.addInstructions(
                landscapePutMatch.index + 1,
                """
                    iget t0, v$settingsReg, $SETTINGS_CLASS->postColumnsPortrait:I
                    invoke-static { v$prefsReg, t0 }, $EXTENSION_CLASS->loadUnfoldedColumns(Landroid/content/SharedPreferences;I)I
                    move-result t0
                    iput t0, v$settingsReg, $SETTINGS_CLASS->postColumnsUnfolded:I
                """,
            )
        }

        // 5. Return postColumnsUnfolded on the portrait path of UiSingleton.d(int, boolean) when unfolded.
        UiSingletonGetColumnsFingerprint.let { match ->
            val portraitGetMatch = match.instructionMatches[1]
            val settingsReg = portraitGetMatch.getInstruction<TwoRegisterInstruction>().registerB

            match.method.addInstructions(
                portraitGetMatch.index,
                """
                    invoke-static {}, $EXTENSION_CLASS->shouldUseUnfoldedColumns()Z
                    move-result t0
                    if-eqz t0, :use_portrait
                    iget t0, v$settingsReg, $SETTINGS_CLASS->postColumnsUnfolded:I
                    if-lez t0, :use_portrait
                    return t0
                    :use_portrait
                    nop
                """,
            )
        }

        // 6. Wire up or hide the preference in PreferencesPostCardViewFragment.C3(Bundle, String).
        val setVisibleMethod = PreferenceSetVisibleFingerprint.originalMethod.let {
            "${it.definingClass}->${it.name}(Z)V"
        }

        val (refreshPreviewMethod, getKeyMethodName) = run {
            val previewRef = CardViewColumnsPortraitChangeFingerprint.instructionMatches[1].methodReference
            val keyRef = SyncListPreferenceBindFingerprint.instructionMatches[0].methodReference
            previewRef.toMethodSignature() to keyRef.name
        }

        CardViewPreferencesFingerprint.let { match ->
            val findPrefRef = match.instructionMatches[1].methodReference
            val listenerClassType =
                match.instructionMatches[3].getInstruction<ReferenceInstruction>().reference as TypeReference
            val listenerInitRef = match.instructionMatches[4].methodReference
            val setListenerRef = match.instructionMatches[5].methodReference

            match.method.addInstructions(
                match.instructionMatches[5].index + 1,
                """
                    const-string t0, "$PREF_KEY"
                    invoke-virtual { p0, t0 }, ${findPrefRef.toMethodSignature()}
                    move-result-object t0
                    if-eqz t0, :skip_unfolded_pref
                    invoke-static {}, $EXTENSION_CLASS->isFoldableDevice()Z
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

        // 7. Handle changes to post_columns_unfolded and track portrait updates in ra/m.x4.
        CardViewColumnsPortraitChangeFingerprint.method.addInstructions(
            0,
            """
                invoke-virtual { p1 }, Landroidx/preference/Preference;->$getKeyMethodName()Ljava/lang/String;
                move-result-object t0
                const-string t1, "$PREF_KEY"
                invoke-virtual { t1, t0 }, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
                move-result t0
                if-eqz t0, :portrait_pref
                invoke-static {}, Lcom/laurencedawson/reddit_sync/singleton/SettingsSingleton;->x()$SETTINGS_CLASS
                move-result-object t0
                invoke-static { p2 }, $EXTENSION_CLASS->onUnfoldedColumnsChanged(Ljava/lang/Object;)I
                move-result t1
                iput t1, t0, $SETTINGS_CLASS->postColumnsUnfolded:I
                invoke-virtual { p0 }, $refreshPreviewMethod
                move-result t0
                return t0
                :portrait_pref
                invoke-static { p2 }, $EXTENSION_CLASS->onPortraitColumnsChanged(Ljava/lang/Object;)V
            """,
        )

        // 8. Exclude post_columns_unfolded from settings search on non-foldable devices.
        SearchPreferencesFilterFingerprint.method.addInstructions(
            0,
            """
                invoke-static { p1 }, $EXTENSION_CLASS->shouldIncludePreferenceInSearch(Ljava/lang/String;)Z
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

private fun MethodReference.toMethodSignature(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"
