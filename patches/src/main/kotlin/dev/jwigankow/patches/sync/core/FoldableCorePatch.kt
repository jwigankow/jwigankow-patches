package dev.jwigankow.patches.sync.core

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal val foldableCorePatch = patch {
    extendWith("extensions/sync.mpe")

    execute {
        FoldableMenuRegistry.reset()

        // Reserve screen id for Settings -> Foldable.
        resourceXml("res/values/integers.xml").use { integers ->
            integers.root.appendChild("integer") {
                setAttribute("name", "FOLDABLE")
                text = FOLDABLE_SCREEN_ID.toString()
            }
        }

        // Initialize hinge-angle sensor monitoring and Activity lifecycle tracking.
        RedditApplicationOnCreateFingerprint.method.apply {
            addInstruction(
                indexOfOpcode(Opcode.INVOKE_SUPER) + 1,
                "invoke-static { p0 }, $FOLDABLE_STATE_CLASS->init(Landroid/app/Application;)V",
            )
        }

        // Notify foldable extension modules whenever Sync loads SharedPreferences.
        SettingsLoadFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val landscapePutIdx = indexOfFieldAccess(
                Opcode.IPUT,
                SETTINGS_CLASS,
                "postColumnsLandscape",
                "I",
            )
            var getStringIdx = -1
            for (i in landscapePutIdx - 1 downTo 0) {
                val ref = (instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
                if (ref?.definingClass == "Landroid/content/SharedPreferences;" && ref.name == "getString") {
                    getStringIdx = i
                    break
                }
            }
            if (getStringIdx < 0) {
                throw PatchException("SharedPreferences.getString not found before postColumnsLandscape iput")
            }
            val prefsReg = (instructions[getStringIdx] as FiveRegisterInstruction).registerC

            addInstruction(
                landscapePutIdx + 1,
                "invoke-static { v$prefsReg }, $FOLDABLE_STATE_CLASS->onSettingsLoaded(Landroid/content/SharedPreferences;)V",
            )
        }

        // Mix registered foldable preferences into Settings.getHash(boolean) so Sync
        // automatically recreates activities when any foldable setting changes.
        SettingsGetHashFingerprint.method.apply {
            val instructions = implementation!!.instructions
            val returnIdx = instructions.indexOfLast { it.opcode == Opcode.RETURN }
            if (returnIdx < 0) {
                throw PatchException("No return instruction found in Settings.getHash")
            }
            val retReg = (instructions[returnIdx] as OneRegisterInstruction).registerA

            addInstructions(
                returnIdx,
                """
                    invoke-static { v$retReg }, $FOLDABLE_STATE_CLASS->mixSettingsHash(I)I
                    move-result v$retReg
                """,
            )
        }

        // Route Settings -> Foldable fragment and title in PreferenceWrapperFragment.
        val highlightField = classDefBy(PREF_WRAPPER_CLASS).instanceFields.singleOrNull {
            it.type == "Ljava/lang/String;"
        } ?: throw PatchException("Could not find highlight String field on PreferenceWrapperFragment")
        val screenIdMethodName = PreferenceWrapperScreenIdFingerprint.originalMethod.name

        PreferenceWrapperScreenForFingerprint.method.addInstructions(
            0,
            """
                iget-object t0, p0, $PREF_WRAPPER_CLASS->${highlightField.name}:Ljava/lang/String;
                invoke-static { p1, t0 }, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->screenFor(ILjava/lang/String;)Lpa/d;
                move-result-object t0
                if-eqz t0, :not_foldable_screen
                return-object t0
                :not_foldable_screen
                nop
            """,
        )

        PreferenceWrapperTitleForFingerprint.method.addInstructions(
            0,
            """
                invoke-virtual { p0 }, $PREF_WRAPPER_CLASS->$screenIdMethodName()I
                move-result t0
                invoke-static { t0 }, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->titleFor(I)Ljava/lang/String;
                move-result-object t0
                if-eqz t0, :not_foldable_title
                return-object t0
                :not_foldable_title
                nop
            """,
        )

        // Hide the Foldable root entry on non-foldable devices.
        hidePreferenceOnNonFoldables(
            PreferencesRootFragmentFingerprint.method,
            PreferencesRootFragmentFingerprint.instructionMatches[1].methodReference.toMethodSignature(),
            preferenceSetVisibleSignature(),
            FOLDABLE_SCREEN_ID.toString(),
        )

        // Exclude foldable preferences from settings search on non-foldable devices.
        SearchPreferencesFilterFingerprint.method.addInstructions(
            0,
            """
                invoke-static { p1 }, $FOLDABLE_STATE_CLASS->shouldIncludePreferenceInSearch(Ljava/lang/String;)Z
                move-result t0
                if-nez t0, :continue_search_filter
                const/4 t0, 0x0
                return t0
                :continue_search_filter
                nop
            """,
        )

        // Index cat_foldable.xml in Settings Search on foldable devices.
        val o3Sig = SearchPreferencesInitFingerprint.instructionMatches[0]
            .methodReference.toMethodSignature()
        SearchPreferencesInitFingerprint.method.apply {
            val firstO3Idx = implementation!!.instructions.indexOfFirst { instr ->
                instr.opcode == Opcode.INVOKE_VIRTUAL &&
                    ((instr as? ReferenceInstruction)?.reference as? MethodReference)
                        ?.toMethodSignature() == o3Sig
            }
            if (firstO3Idx < 0) {
                throw PatchException("No O3 call found in SearchPreferencesFragment.C3")
            }
            addInstructions(
                firstO3Idx + 1,
                """
                    invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                    move-result t0
                    if-eqz t0, :skip_foldable_search_init
                    invoke-static {}, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->getFoldableXmlResId()I
                    move-result t0
                    if-eqz t0, :skip_foldable_search_init
                    invoke-static {}, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->prepareSearchEntries()Ljava/util/ArrayList;
                    move-result-object t1
                    invoke-virtual { p0, t0, t1 }, $o3Sig
                    :skip_foldable_search_init
                    nop
                """,
            )
        }

        val l3Sig = SearchPreferencesQueryFingerprint.instructionMatches[1]
            .methodReference.toMethodSignature()
        SearchPreferencesQueryFingerprint.method.apply {
            val firstL3Idx = implementation!!.instructions.indexOfFirst { instr ->
                (instr.opcode == Opcode.INVOKE_VIRTUAL || instr.opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
                    ((instr as? ReferenceInstruction)?.reference as? MethodReference)
                        ?.toMethodSignature() == l3Sig
            }
            if (firstL3Idx < 0) {
                throw PatchException("No L3 call found in SearchPreferencesFragment.S3")
            }
            addInstructions(
                firstL3Idx + 1,
                """
                    invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
                    move-result v0
                    if-eqz v0, :skip_foldable_search_query
                    invoke-static {}, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->getFoldableIconResId()I
                    move-result v4
                    if-eqz v4, :skip_foldable_search_query
                    move-object v0, p0
                    move-object v1, p1
                    const-string v2, "Foldable"
                    invoke-static {}, $FOLDABLE_SETTINGS_FRAGMENT_CLASS->getSearchEntries()Ljava/util/ArrayList;
                    move-result-object v3
                    const/16 v5, $FOLDABLE_SCREEN_ID
                    const/4 v6, 0x0
                    invoke-virtual/range { v0 .. v6 }, $l3Sig
                    :skip_foldable_search_query
                    nop
                """,
            )
        }
    }

    finalize {
        val catFoldable = resourceFile("res/xml/cat_foldable.xml")
        catFoldable.parentFile?.mkdirs()
        catFoldable.writeText(FoldableMenuRegistry.buildXml())

        if (FoldableMenuRegistry.hasEntries()) {
            resourceXml("res/xml/cat_root.xml").use { xml ->
                val tabletEntry = xml.elementByAttribute("app:preference_ref", "@integer/TABLET")
                val parent = tabletEntry.parent
                    ?: throw PatchException("Could not find parent category for TABLET in cat_root.xml")
                parent.insertChild(
                    tabletEntry.index + 1,
                    "com.laurencedawson.reddit_sync.ui.preferences.custom.RootPreference",
                ) {
                    setAttribute("android:title", "Foldable")
                    setAttribute("android:summary", "Columns, layout, media & posture options for foldables")
                    setAttribute("app:custom_icon", "@drawable/outline_dual_pane")
                    setAttribute("app:preference_ref", "@integer/FOLDABLE")
                }
            }
        }
    }
}
