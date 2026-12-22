/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.home

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException

class AppItem(val info: ApplicationInfo, val entry: AppEntry)

/**
 * The installed apps. Seeing all of them needs QUERY_ALL_PACKAGES, which the manifest declares;
 * this build is private and sideloaded, so no store policy applies to it.
 */
object InstalledApps {
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            )
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Blocking; call off the main thread. Biggest first. */
    fun load(context: Context, hasUsageAccess: Boolean): List<AppItem> {
        val packageManager = context.packageManager
        val launchable = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).mapTo(HashSet()) { it.activityInfo.packageName }
        val statsManager =
            if (hasUsageAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(StorageStatsManager::class.java)
            } else {
                null
            }
        return packageManager.getInstalledApplications(0)
            .filter { AppSizes.isListed(it.flags, it.packageName in launchable) }
            .map {
                val usage =
                    if (statsManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        usageOf(statsManager, it)
                    } else {
                        null
                    }
                val label = it.loadLabel(packageManager).toString()
                AppItem(it, AppEntry(it.packageName, label, apkBytesOf(it), usage))
            }
            .sortedWith(compareBy(AppSizes.order) { it.entry })
    }

    private fun apkBytesOf(info: ApplicationInfo): Long =
        (listOfNotNull(info.publicSourceDir) + info.splitPublicSourceDirs.orEmpty())
            .sumOf { File(it).length() }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun usageOf(manager: StorageStatsManager, info: ApplicationInfo): AppUsage? =
        try {
            val stats = manager.queryStatsForPackage(
                info.storageUuid, info.packageName, Process.myUserHandle()
            )
            AppUsage(stats.appBytes, stats.dataBytes, stats.cacheBytes)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
}
