package dev.jwigankow.syncfoldable.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    val COMPATIBILITY_SYNC = Compatibility(
        name = "Sync",
        packageName = "com.laurencedawson.reddit_sync",
        apkFileType = ApkFileType.APK,
        appIconColor = 0x1E88E5,
        targets = listOf(
            AppTarget(
                version = "v23.06.30-13:39"
            )
        )
    )
}
