package dev.jwigankow.patches.sync

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import dev.jwigankow.patches.shared.Constants.COMPATIBILITY_SYNC
import dev.jwigankow.patches.sync.core.foldableCorePatch

private const val EXTENSION_CLASS =
    "Ldev/jwigankow/patches/extension/sync/WindowMetricsPatch;"

private object WindowUtilsWidthFingerprint : Fingerprint(
    definingClass = "Lt7/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/view/Display;",
            name = "getWidth",
        ),
    ),
)

private object WindowUtilsHeightFingerprint : Fingerprint(
    definingClass = "Lt7/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = emptyList(),
    filters = listOf(
        methodCall(
            definingClass = "Landroid/view/Display;",
            name = "getHeight",
        ),
    ),
)

@Suppress("unused")
val fixWindowMetricsPatch = patch(
    name = "Fix foldable window metrics",
    description = "Replaces deprecated Display.getWidth()/getHeight() with WindowMetrics bounds on Android 11+ for accurate foldable and multi-window sizing.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_SYNC)

    dependsOn(foldableCorePatch)

    execute {
        WindowUtilsWidthFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->getWindowWidth()I
                move-result t0
                if-lez t0, :fallback_width
                return t0
                :fallback_width
                nop
            """,
        )

        WindowUtilsHeightFingerprint.method.addInstructions(
            0,
            """
                invoke-static {}, $EXTENSION_CLASS->getWindowHeight()I
                move-result t0
                if-lez t0, :fallback_height
                return t0
                :fallback_height
                nop
            """,
        )
    }
}
