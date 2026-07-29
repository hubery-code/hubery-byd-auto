package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.hubery.byd.auto.util.FileLogger

/**
 * Sends "home" and "company" navigation commands to supported AMap variants.
 *
 * The BYD URI scheme is used by the customized AMap build on DiLink. The other
 * schemes keep the same button actions testable with AMap Auto or phone AMap.
 */
object MapNavigationManager {
    private const val TAG = "MapNavigationManager"

    private val mapTargets = listOf(
        MapTarget(
            packageName = "com.byd.automap",
            homeUri = "bydautomap://launch_go_home",
            companyUri = "bydautomap://launch_go_company"
        ),
        MapTarget(
            packageName = "com.byd.naviauto",
            homeUri = "bydautomap://launch_go_home",
            companyUri = "bydautomap://launch_go_company"
        ),
        MapTarget(
            packageName = "com.autonavi.amapauto",
            homeUri = "androidauto://navi2SpecialDest?dest=home",
            companyUri = "androidauto://navi2SpecialDest?dest=crop"
        ),
        MapTarget(
            packageName = "com.autonavi.minimap",
            homeUri = "amapuri://navi2SpecialDest?dest=home",
            companyUri = "amapuri://navi2SpecialDest?dest=crop"
        )
    )

    fun navigateHome(context: Context): Boolean {
        return navigate(context, Destination.HOME)
    }

    fun navigateToCompany(context: Context): Boolean {
        return navigate(context, Destination.COMPANY)
    }

    private fun navigate(context: Context, destination: Destination): Boolean {
        val target = mapTargets.firstOrNull {
            context.packageManager.getLaunchIntentForPackage(it.packageName) != null
        }

        if (target == null) {
            FileLogger.w(TAG, "No supported AMap package is installed")
            return false
        }

        val uri = when (destination) {
            Destination.HOME -> target.homeUri
            Destination.COMPANY -> target.companyUri
        }
        val navigationIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage(target.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        return try {
            context.startActivity(navigationIntent)
            FileLogger.i(
                TAG,
                "Sent ${destination.logName} navigation command to ${target.packageName}"
            )
            true
        } catch (error: Exception) {
            FileLogger.e(
                TAG,
                "Navigation command failed for ${target.packageName}; opening map instead",
                error
            )
            launchMapFallback(context, target.packageName)
        }
    }

    private fun launchMapFallback(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            ?: return false

        return try {
            context.startActivity(launchIntent)
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Unable to open fallback map: $packageName", error)
            false
        }
    }

    private enum class Destination(val logName: String) {
        HOME("home"),
        COMPANY("company")
    }

    private data class MapTarget(
        val packageName: String,
        val homeUri: String,
        val companyUri: String
    )
}
