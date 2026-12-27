package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import dev.jwigankow.patches.sync.core.SETTINGS_CLASS

internal object UiSingletonGetColumnsFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/singleton/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = listOf("I", "Z"),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsLandscape",
            type = "I",
        ),
        fieldAccess(
            opcode = Opcode.IGET,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsPortrait",
            type = "I",
        ),
    ),
)

internal object CardViewPreferencesFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("post_columns_portrait"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
        opcode(Opcode.NEW_INSTANCE, MatchAfterImmediately()),
        methodCall(
            name = "<init>",
            parameters = listOf("L"),
        ),
        methodCall(
            definingClass = "Landroidx/preference/Preference;",
            returnType = "V",
        ),
        string("post_columns_landscape"),
    ),
)

internal object CardViewLandscapePreferencesFingerprint : Fingerprint(
    classFingerprint = CardViewPreferencesFingerprint,
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;", "Ljava/lang/String;"),
    filters = listOf(
        string("post_columns_landscape"),
        methodCall(
            returnType = "Landroidx/preference/Preference;",
            parameters = listOf("Ljava/lang/CharSequence;"),
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
        opcode(Opcode.NEW_INSTANCE, MatchAfterImmediately()),
        methodCall(
            name = "<init>",
            parameters = listOf("L"),
        ),
        methodCall(
            definingClass = "Landroidx/preference/Preference;",
            returnType = "V",
        ),
        string("card_title"),
    ),
)

internal object CardViewColumnsPortraitChangeFingerprint : Fingerprint(
    classFingerprint = CardViewPreferencesFingerprint,
    returnType = "Z",
    parameters = listOf("Landroidx/preference/Preference;", "Ljava/lang/Object;"),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IPUT,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsPortrait",
            type = "I",
        ),
        methodCall(
            returnType = "Z",
            parameters = emptyList(),
        ),
    ),
)

internal object CardViewColumnsLandscapeChangeFingerprint : Fingerprint(
    classFingerprint = CardViewPreferencesFingerprint,
    returnType = "Z",
    parameters = listOf("Landroidx/preference/Preference;", "Ljava/lang/Object;"),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IPUT,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsLandscape",
            type = "I",
        ),
        methodCall(
            returnType = "Z",
            parameters = emptyList(),
        ),
    ),
)
