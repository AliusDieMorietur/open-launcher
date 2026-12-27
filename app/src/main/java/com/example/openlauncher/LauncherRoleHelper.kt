package com.example.openlauncher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.provider.Settings

class LauncherRoleHelper(private val context: Context) {

    private val roleManager: RoleManager?
        get() = context.getSystemService(RoleManager::class.java)

    fun isDefaultHomeLauncher(): Boolean {
        val manager = roleManager
        if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
            return manager.isRoleHeld(RoleManager.ROLE_HOME)
        }
        return resolveCurrentHomeActivity()?.activityInfo?.packageName == context.packageName
    }

    fun getCurrentDefaultHomeLabel(): String? {
        val resolveInfo = resolveCurrentHomeActivity() ?: return null
        val packageName = resolveInfo.activityInfo?.packageName ?: return null
        if (packageName == "android") return null
        return resolveInfo.loadLabel(context.packageManager)
            ?.toString()
            ?.takeIf { it.isNotBlank() }
    }

    fun createRequestDefaultHomeIntent(): Intent? {
        val manager = roleManager ?: return null
        if (!manager.isRoleAvailable(RoleManager.ROLE_HOME) || manager.isRoleHeld(RoleManager.ROLE_HOME)) {
            return null
        }
        return manager.createRequestRoleIntent(RoleManager.ROLE_HOME)
    }

    fun homeSettingsCandidateIntents(): List<Intent> {
        return listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    }

    fun createDefaultHomeLaunchIntent(): Intent {
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    private fun resolveCurrentHomeActivity(): ResolveInfo? {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
    }

    private fun resolveActivity(intent: Intent, flags: Int = 0): ResolveInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, flags)
        }
    }
}
