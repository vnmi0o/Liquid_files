/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.openwith

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.app.packageManager
import me.zhanghai.android.files.viewer.saveas.SaveAsActivity

/** The apps chosen under Settings > Open with. */
object DefaultApps {
    data class Choice(val packageName: String, val label: String)

    /**
     * Addresses a view [intent] to the app chosen for its type. Nothing changes when none is
     * chosen, or when that app is gone or cannot open this file, so the system decides as before.
     */
    fun applyTo(intent: Intent) {
        val packageName = chosenPackage(intent.type) ?: return
        val handler = handlers(Intent(intent).setPackage(packageName)).firstOrNull() ?: return
        if (packageName == application.packageName) {
            // By name, so that our own "Save as" screen is not offered beside the viewer.
            intent.setClassName(packageName, handler.name)
        } else {
            intent.setPackage(packageName)
        }
    }

    /** Takes the default off again, so that a chooser offers every app. */
    fun removeFrom(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) {
            return
        }
        val packageName = chosenPackage(intent.type) ?: return
        if (intent.`package` == packageName || intent.component?.packageName == packageName) {
            intent.setPackage(null)
            intent.component = null
        }
    }

    /** The apps that say they can view files of [category], by name. */
    fun choices(category: OpenWithCategory): List<Choice> {
        val uri = Uri.parse("content://${application.packageName}.openwith/file")
        return category.queryTypes
            .flatMap { handlers(Intent(Intent.ACTION_VIEW).setDataAndType(uri, it)) }
            .distinctBy { it.packageName }
            .map {
                Choice(it.packageName, it.applicationInfo.loadLabel(packageManager).toString())
            }
            .sortedBy { it.label.lowercase() }
    }

    /** The name of the app, or null when it is not installed any more. */
    fun labelOf(packageName: String): String? =
        try {
            packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }

    private fun chosenPackage(mimeType: String?): String? {
        val category = OpenWithCategory.of(mimeType) ?: return null
        return defaultSharedPreferences
            .getString(application.getString(category.keyRes), null)
            ?.takeIf { it.isNotEmpty() }
    }

    private fun handlers(intent: Intent): List<ActivityInfo> =
        packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }
            .filter {
                if (it.packageName == application.packageName) {
                    it.name != SaveAsActivity::class.java.name
                } else {
                    it.exported
                }
            }
}
