package com.example.openlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import java.text.Normalizer
import java.util.Locale

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val sectionKey: String,
    val icon: Drawable,
    val userHandle: UserHandle = Process.myUserHandle()
) {
    val componentKey: String
        get() = "$packageName/$activityName"
}

object SectionIndexer {
    private val cyrillicToLatin = mapOf(
        'А' to 'A', 'Б' to 'B', 'В' to 'V', 'Г' to 'G', 'Д' to 'D',
        'Е' to 'E', 'Ё' to 'E', 'Ж' to 'Z', 'З' to 'Z', 'И' to 'I',
        'Й' to 'I', 'К' to 'K', 'Л' to 'L', 'М' to 'M', 'Н' to 'N',
        'О' to 'O', 'П' to 'P', 'Р' to 'R', 'С' to 'S', 'Т' to 'T',
        'У' to 'U', 'Ф' to 'F', 'Х' to 'H', 'Ц' to 'C', 'Ч' to 'C',
        'Ш' to 'S', 'Щ' to 'S', 'Э' to 'E', 'Ю' to 'Y', 'Я' to 'Y',
        'Ї' to 'I', 'І' to 'I', 'Є' to 'E', 'Ґ' to 'G'
    )

    fun sectionKeyFor(label: String): String {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return "#"

        val firstChar = trimmed.first().uppercaseChar()
        cyrillicToLatin[firstChar]?.let { return it.toString() }

        val normalized = Normalizer.normalize(firstChar.toString(), Normalizer.Form.NFD)
            .firstOrNull { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            ?.uppercaseChar()
            ?: firstChar

        return if (normalized in 'A'..'Z') normalized.toString() else "#"
    }

    fun compareSectionKeys(a: String, b: String): Int {
        if (a == b) return 0
        if (a == "#") return -1
        if (b == "#") return 1
        return a.compareTo(b)
    }
}

object AppSearchFilter {
    fun filter(apps: List<AppEntry>, rawQuery: String): List<AppEntry> =
        filterByLabel(apps, rawQuery) { it.label }

    fun <T> filterByLabel(items: List<T>, rawQuery: String, labelOf: (T) -> String): List<T> {
        val query = rawQuery.trim().lowercase(Locale.getDefault())
        if (query.isEmpty()) return items

        val prefixMatches = mutableListOf<T>()
        val containsMatches = mutableListOf<T>()
        for (item in items) {
            val lowerLabel = labelOf(item).lowercase(Locale.getDefault())
            when {
                lowerLabel.startsWith(query) -> prefixMatches.add(item)
                lowerLabel.contains(query) -> containsMatches.add(item)
            }
        }
        return prefixMatches + containsMatches
    }
}

class AppRepository(private val context: Context) {

    private val launcherApps: LauncherApps?
        get() = context.getSystemService(LauncherApps::class.java)

    fun loadInstalledApps(): List<AppEntry> {
        val selfPackage = context.packageName
        val entries = loadViaLauncherApps(selfPackage).ifEmpty {
            loadViaPackageManager(selfPackage)
        }

        return entries.sortedWith(
            Comparator { a, b ->
                val sectionCmp = SectionIndexer.compareSectionKeys(a.sectionKey, b.sectionKey)
                if (sectionCmp != 0) {
                    sectionCmp
                } else {
                    a.label.lowercase(Locale.getDefault())
                        .compareTo(b.label.lowercase(Locale.getDefault()))
                }
            }
        )
    }

    fun launchApp(app: AppEntry, sourceBounds: Rect? = null): Boolean {
        val component = ComponentName(app.packageName, app.activityName)
        val service = launcherApps
        if (service != null) {
            try {
                service.startMainActivity(component, app.userHandle, sourceBounds, null)
                return true
            } catch (_: Exception) {
                // Fall back to standard implicit activity launch below.
            }
        }
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                this.component = component
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openAppInfo(app: AppEntry) {
        val service = launcherApps
        if (service != null) {
            try {
                service.startAppDetailsActivity(
                    ComponentName(app.packageName, app.activityName),
                    app.userHandle,
                    null,
                    null
                )
                return
            } catch (_: Exception) {
                // Fall back to standard settings intent.
            }
        }
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", app.packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    fun isUninstallable(app: AppEntry): Boolean {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    app.packageName,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(app.packageName, 0)
            }
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            !isSystem || isUpdatedSystem
        } catch (_: Exception) {
            false
        }
    }

    fun uninstallApp(app: AppEntry): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", app.packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadViaLauncherApps(selfPackage: String): List<AppEntry> {
        val service = launcherApps ?: return emptyList()
        val results = mutableListOf<AppEntry>()
        val profiles = service.profiles.ifEmpty { listOf(Process.myUserHandle()) }
        for (profile in profiles) {
            val activities = try {
                service.getActivityList(null, profile)
            } catch (_: Exception) {
                emptyList()
            }
            for (info in activities) {
                val pkg = info.componentName.packageName
                if (pkg == selfPackage) continue
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg }
                val icon = info.getBadgedIcon(0)
                results.add(
                    AppEntry(
                        packageName = pkg,
                        activityName = info.componentName.className,
                        label = label,
                        sectionKey = SectionIndexer.sectionKeyFor(label),
                        icon = icon,
                        userHandle = info.user
                    )
                )
            }
        }
        return results
    }

    private fun loadViaPackageManager(selfPackage: String): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        return resolved.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            val pkg = activityInfo.packageName ?: return@mapNotNull null
            if (pkg == selfPackage) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            AppEntry(
                packageName = pkg,
                activityName = activityInfo.name,
                label = label,
                sectionKey = SectionIndexer.sectionKeyFor(label),
                icon = info.loadIcon(pm)
            )
        }
    }
}
