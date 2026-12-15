package com.jrsapp.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.jrsapp.BuildConfig
import java.io.File

internal object UpdateInstaller {
    val enabled = BuildConfig.BUILD_TYPE == "release" && BuildConfig.APPLICATION_ID == "com.jrsapp"

    @Suppress("DEPRECATION")
    fun matchesInstalledApp(context: Context, apk: File, expectedVersion: String): Boolean {
        if (!enabled) return false
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
            info.signingInfo?.apkContentsSigners?.toSet().orEmpty() else info.signatures?.toSet().orEmpty()
        val trusted = signers(installed)
        return candidate.packageName == installed.packageName &&
            candidate.versionName == expectedVersion &&
            PackageInfoCompat.getLongVersionCode(candidate) > PackageInfoCompat.getLongVersionCode(installed) &&
            trusted.isNotEmpty() && trusted == signers(candidate)
    }

    fun canInstall(context: Context) = enabled && context.packageManager.canRequestPackageInstalls()

    fun openSettings(context: Context) {
        check(enabled)
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")))
    }

    fun install(context: Context, apk: File) {
        check(canInstall(context) && apk.isFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
