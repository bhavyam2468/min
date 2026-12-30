package dev.bhavyam.min.modules.notifications

import android.content.pm.PackageManager

/** The name of the app [packageName], or null once it is uninstalled (or not visible to min). */
internal fun PackageManager.labelOf(packageName: String): String? = try {
    getApplicationLabel(getApplicationInfo(packageName, 0)).toString()
} catch (e: PackageManager.NameNotFoundException) {
    null
}
