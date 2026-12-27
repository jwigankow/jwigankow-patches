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
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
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
    "Ldev/jwigankow/patches/extension/sync/UnfoldedMediaLayoutPatch;"
private const val GRID_COLUMNS_KEY = "foldable_grid_columns"
private const val GRID_ENTRIES = "foldable_grid_columns_entries"
private const val GRID_VALUES = "foldable_grid_columns_values"
private const val GRID_DEFAULT = "foldable_grid_columns_default"

private const val PREVIEW_HEIGHT_KEY = "foldable_card_preview_height"
private const val PREVIEW_ENTRIES = "foldable_card_preview_height_entries"
private const val PREVIEW_VALUES = "foldable_card_preview_height_values"
private const val PREVIEW_DEFAULT = "foldable_card_preview_height_default"

internal object PreferencesImagesFragmentFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("directory_media"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
    ),
)

private object ImageGridCellWidthFingerprint : Fingerprint(
    definingClass = "Lma/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/content/res/Resources;",
            name = "getInteger",
        ),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        methodCall(
            definingClass = "Landroid/content/res/Resources;",
            name = "getDimensionPixelOffset",
        ),
    ),
)

private object ImageGridAdapterGetCountFingerprint : Fingerprint(
    definingClass = "Lma/",
    name = "getCount",
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/content/res/Resources;",
            name = "getInteger",
        ),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.REM_INT, MatchAfterImmediately()),
    ),
)

private object ImageGridOnViewCreatedFingerprint : Fingerprint(
    classFingerprint = ImageGridCellWidthFingerprint,
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/widget/GridView;",
            name = "setAdapter",
        ),
    ),
)

private object CardPreviewMaxHeightFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/ui/views/posts/cards/CardPostPreviewHelper;",
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        literal(180),
        methodCall(
            definingClass = "Lt7/",
            returnType = "I",
            parameters = listOf("I"),
        ),
    ),
)

@Suppress("unused")
val unfoldedMediaLayoutPatch = patch(
    name = "Unfolded media layout",
    description = "Adds unfolded gallery grid column count (Media settings) and card preview max height (Cards settings) options.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        appendStringArrayResource(GRID_ENTRIES, listOf("Default", "3", "4", "5", "6"))
        appendStringArrayResource(GRID_VALUES, listOf("0", "3", "4", "5", "6"))
        appendStringResource(GRID_DEFAULT, "0")

        appendStringArrayResource(
            PREVIEW_ENTRIES,
            listOf("180dp (Default)", "240dp", "300dp", "360dp", "420dp"),
        )
        appendStringArrayResource(PREVIEW_VALUES, listOf("180", "240", "300", "360", "420"))
        appendStringResource(PREVIEW_DEFAULT, "180")

        val gridAttrs = linkedMapOf(
            "android:entries" to "@array/$GRID_ENTRIES",
            "android:entryValues" to "@array/$GRID_VALUES",
            "android:title" to "Gallery grid columns (unfolded)",
            "android:summary" to "%s",
            "android:key" to GRID_COLUMNS_KEY,
            "android:defaultValue" to "@string/$GRID_DEFAULT",
        )
        FoldableMenuRegistry.register(
            FoldableSection.MEDIA,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            gridAttrs,
        )

        val previewAttrs = linkedMapOf(
            "android:entries" to "@array/$PREVIEW_ENTRIES",
            "android:entryValues" to "@array/$PREVIEW_VALUES",
            "android:title" to "Card image max height (unfolded)",
            "android:summary" to "%s",
            "android:key" to PREVIEW_HEIGHT_KEY,
            "android:defaultValue" to "@string/$PREVIEW_DEFAULT",
        )
        FoldableMenuRegistry.register(
            FoldableSection.FEED_AND_CARDS,
            "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            previewAttrs,
        )

        resourceXml("res/xml/cat_images.xml").use { xml ->
            val autoRotate = xml.elementByAttribute("android:key", "view_auto_rotate")
            val parent = autoRotate.parent
                ?: throw PatchException("Could not find parent category for view_auto_rotate")
            parent.insertChild(
                autoRotate.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                gridAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        resourceXml("res/xml/cat_post_card_view.xml").use { xml ->
            val fullHeight = xml.elementByAttribute("android:key", "card_image_full_height")
            val parent = fullHeight.parent
                ?: throw PatchException("Could not find parent category for card_image_full_height")
            parent.insertChild(
                fullHeight.index + 1,
                "com.laurencedawson.reddit_sync.ui.preferences.defaults.SyncListPreference",
            ) {
                previewAttrs.forEach { (k, v) -> setAttribute(k, v) }
            }
        }

        registerExtensionInOnCreate(EXTENSION_CLASS)

        ImageGridCellWidthFingerprint.let { match ->
            val moveResult = match.instructionMatches[1]
            val reg = moveResult.getInstruction<OneRegisterInstruction>().registerA
            match.method.addInstructions(
                moveResult.index + 1,
                """
                    invoke-static { v$reg }, $EXTENSION_CLASS->getGridColumns(I)I
                    move-result v$reg
                """,
            )
        }

        ImageGridAdapterGetCountFingerprint.let { match ->
            val moveResult = match.instructionMatches[1]
            val reg = moveResult.getInstruction<OneRegisterInstruction>().registerA
            match.method.addInstructions(
                moveResult.index + 1,
                """
                    invoke-static { v$reg }, $EXTENSION_CLASS->getGridColumns(I)I
                    move-result v$reg
                """,
            )
        }

        ImageGridOnViewCreatedFingerprint.let { match ->
            val setAdapterMatch = match.instructionMatches[0]
            val gridReg = setAdapterMatch.getInstruction<FiveRegisterInstruction>().registerC
            match.method.addInstructions(
                setAdapterMatch.index,
                """
                    invoke-static { v$gridReg }, $EXTENSION_CLASS->applyGridColumns(Landroid/widget/GridView;)V
                """,
            )
        }

        CardPreviewMaxHeightFingerprint.let { match ->
            val literalMatch = match.instructionMatches[0]
            val reg = literalMatch.getInstruction<OneRegisterInstruction>().registerA
            match.method.addInstructions(
                literalMatch.index + 1,
                """
                    invoke-static { v$reg }, $EXTENSION_CLASS->getCardPreviewHeightDp(I)I
                    move-result v$reg
                """,
            )
        }

        val setVisibleSig = preferenceSetVisibleSignature()
        hidePreferenceOnNonFoldables(
            PreferencesImagesFragmentFingerprint.method,
            PreferencesImagesFragmentFingerprint.instructionMatches[1].methodReference.toMethodSignature(),
            setVisibleSig,
            GRID_COLUMNS_KEY,
        )
        hidePreferenceOnNonFoldables(
            CardViewPreferencesFingerprint.method,
            CardViewPreferencesFingerprint.instructionMatches[1].methodReference.toMethodSignature(),
            setVisibleSig,
            PREVIEW_HEIGHT_KEY,
        )
    }
}
