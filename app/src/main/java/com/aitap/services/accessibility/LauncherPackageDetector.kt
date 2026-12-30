package com.aitap.services.accessibility

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import timber.log.Timber

/**
 * Rilevatore dinamico dei pacchetti launcher (Home screen).
 *
 * Utilizza [PackageManager.queryIntentActivities] con l'intent
 * `ACTION_MAIN` + `CATEGORY_HOME` per scoprire quali app sono registrate
 * come launcher sul dispositivo.
 *
 * Questo consente di distinguere "Doppio Tap sulla Home" da "Doppio Tap
 * dentro un'altra app" senza hardcodare i nomi dei launcher (Realme UI,
 * ColorOS, launcher di terze parti, ecc.).
 */
object LauncherPackageDetector {

    /**
     * Restituisce la lista dei package name delle app launcher installate.
     *
     * Esempi tipici su Realme/ColorOS: `com.oppo.launcher`, `com.android.launcher3`,
     * `com.realme.launcher`, ecc.
     */
    fun getLauncherPackages(context: Context): List<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfoList: List<ResolveInfo> =
            context.packageManager.queryIntentActivities(intent, 0).toList()

        val packages = resolveInfoList
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()

        Timber.i("Launcher packages rilevati: %s", packages.joinToString(","))
        return packages
    }

    /**
     * Verifica se un dato package name appartiene a un launcher/Home.
     */
    fun isLauncherPackage(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName in getLauncherPackages(context)
    }
}
