package dev.bhavyam.min.settings

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Whether min holds a permission. All-files, Do Not Disturb, notification access and changing
 * system settings are granted on settings pages of their own, so the usual check can't see them.
 */
object Permissions {
    /** Not a runtime permission: access to notifications, given to min's notification listener service. */
    const val NOTIFICATIONS = "dev.bhavyam.min.permission.NOTIFICATION_ACCESS"

    /** Not a permission either: being the app the home button opens. */
    const val HOME = "dev.bhavyam.min.permission.HOME_APP"

    fun isGranted(context: Context, permission: String): Boolean = when (permission) {
        Manifest.permission.MANAGE_EXTERNAL_STORAGE -> Environment.isExternalStorageManager()
        Manifest.permission.ACCESS_NOTIFICATION_POLICY -> context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        Manifest.permission.WRITE_SETTINGS -> Settings.System.canWrite(context)
        HOME -> context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        NOTIFICATIONS -> listener(context)?.let { context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(it) } == true
        else -> context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * The settings pages where [permission] is granted, most specific first, when the user does that
     * on a page of its own rather than in a dialog; empty otherwise.
     */
    fun grantPages(context: Context, permission: String): List<Intent> = when (permission) {
        Manifest.permission.MANAGE_EXTERNAL_STORAGE -> listOf(ownPage(context, Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION))
        Manifest.permission.ACCESS_NOTIFICATION_POLICY -> listOf(ownPage(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        Manifest.permission.WRITE_SETTINGS -> listOf(ownPage(context, Settings.ACTION_MANAGE_WRITE_SETTINGS))
        NOTIFICATIONS -> listOfNotNull(
            listener(context)?.let { Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, it.flattenToString()) },
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        HOME -> listOf(Intent(Settings.ACTION_HOME_SETTINGS))
        else -> emptyList()
    }

    private fun ownPage(context: Context, action: String) = Intent(action, Uri.fromParts("package", context.packageName, null))

    /** min's notification listener service, found in its own manifest so the core need not name it. */
    private fun listener(context: Context): ComponentName? =
        context.packageManager.queryIntentServices(Intent(NotificationListenerService.SERVICE_INTERFACE).setPackage(context.packageName), 0)
            .firstOrNull()?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
}
