package dev.jwigankow.patches.sync.core

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

internal const val SETTINGS_CLASS =
    "Lcom/laurencedawson/reddit_sync/singleton/SettingsSingleton\$Settings;"

internal const val FOLDABLE_STATE_CLASS =
    "Ldev/jwigankow/patches/extension/sync/FoldableState;"

internal object RedditApplicationOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/RedditApplication;",
    name = "onCreate",
    returnType = "V",
    parameters = emptyList(),
)

internal object SettingsLoadFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/singleton/SettingsSingleton;",
    returnType = SETTINGS_CLASS,
    parameters = listOf("Landroid/content/Context;"),
    filters = listOf(
        string("post_columns_portrait"),
        fieldAccess(
            opcode = Opcode.IPUT,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsPortrait",
            type = "I",
        ),
        string("post_columns_landscape"),
        methodCall(
            definingClass = "Landroid/content/SharedPreferences;",
            name = "getString",
        ),
        fieldAccess(
            opcode = Opcode.IPUT,
            definingClass = SETTINGS_CLASS,
            name = "postColumnsLandscape",
            type = "I",
        ),
    ),
)

internal object SettingsGetHashFingerprint : Fingerprint(
    definingClass = SETTINGS_CLASS,
    returnType = "I",
    parameters = listOf("Z"),
    filters = listOf(
        methodCall(
            definingClass = "Ljava/lang/String;",
            name = "hashCode",
        ),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.RETURN, MatchAfterImmediately()),
    ),
)

internal object SearchPreferencesFilterFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf("Ljava/lang/String;"),
    filters = listOf(
        string("ultra_"),
        string("ultra_disabled"),
    ),
)

internal object PreferenceSetVisibleFingerprint : Fingerprint(
    definingClass = "Landroidx/preference/Preference;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Z"),
)

internal object SyncListPreferenceBindFingerprint : Fingerprint(
    definingClass = "Lcom/laurencedawson/reddit_sync/ui/preferences/defaults/SyncListPreference;",
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        methodCall(
            definingClass = "Landroidx/preference/Preference;",
            returnType = "Ljava/lang/String;",
            parameters = emptyList(),
        ),
        methodCall(
            definingClass = "Lorg/apache/commons/lang3/StringUtils;",
            name = "equalsIgnoreCase",
        ),
    ),
)
