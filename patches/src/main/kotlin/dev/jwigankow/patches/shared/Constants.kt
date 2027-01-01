package dev.jwigankow.patches.shared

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

    val COMPATIBILITY_CREATORS = Compatibility(
        name = "Creators' App",
        packageName = "jp.co.sony.ips.portalapp",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x1A1A1A,
        targets = listOf(
            AppTarget(
                version = "3.6.2",
                minSdk = 33,
            )
        )
    )
}
