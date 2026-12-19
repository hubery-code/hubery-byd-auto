package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.hubery.byd.auto.util.FileLogger
import java.net.URLEncoder

/**
 * Sends navigation commands (presets, keyword destinations, nearby search, exit)
 * to supported AMap variants.
 *
 * The BYD URI scheme is used by the customized AMap build on DiLink. The other
 * schemes keep the same actions testable with AMap Auto or phone AMap.
 */
object MapNavigationManager {
    private const val TAG = "MapNavigationManager"
    private const val SOURCE_APP = "hubery_byd_auto"

    private val mapTargets = listOf(
        MapTarget(
            packageName = "com.byd.automap",
            scheme = "bydautomap",
            homeUri = "bydautomap://launch_go_home",
            companyUri = "bydautomap://launch_go_company"
        ),
        MapTarget(
            packageName = "com.byd.launchermap",
            scheme = "bydautomap",
            homeUri = "bydautomap://launch_go_home",
            companyUri = "bydautomap://launch_go_company"
        ),
        MapTarget(
            packageName = "com.byd.naviauto",
            scheme = "bydautomap",
            homeUri = "bydautomap://launch_go_home",
            companyUri = "bydautomap://launch_go_company"
        ),
        MapTarget(
            packageName = "com.autonavi.amapauto",
            scheme = "androidauto",
            homeUri = "androidauto://navi2SpecialDest?dest=home",
            companyUri = "androidauto://navi2SpecialDest?dest=crop"
        ),
        MapTarget(
            packageName = "com.autonavi.minimap",
            scheme = "androidamap",
            homeUri = "amapuri://navi2SpecialDest?dest=home",
            companyUri = "amapuri://navi2SpecialDest?dest=crop"
        )
    )

    internal fun encodeQueryParam(value: String): String {
        return URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
    }

    internal fun isChargingKeyword(keyword: String): Boolean {
        return keyword.trim().contains("充电")
    }

    internal fun buildKeywordNaviUri(scheme: String, destination: String): String {
        val encoded = encodeQueryParam(destination)
        return when (scheme) {
            "bydautomap" -> "bydautomap://searchBase?sourceApplication=$SOURCE_APP&keyword=$encoded"
            "androidamap" -> "androidamap://keywordNavi?sourceApplication=$SOURCE_APP&keyword=$encoded&style=2"
            else -> "$scheme://keywordNavi?sourceApplication=$SOURCE_APP&keyword=$encoded&keywords=$encoded&style=2"
        }
    }

    internal fun buildSearchNearbyUri(scheme: String, keyword: String): String {
        val trimmed = keyword.trim()
        if (scheme == "bydautomap") {
            return if (isChargingKeyword(trimmed)) {
                "bydautomap://launch_go_charge"
            } else {
                val effectiveQuery = if (trimmed.contains("附近")) trimmed else "附近$trimmed"
                "bydautomap://searchBase?sourceApplication=$SOURCE_APP&keyword=${encodeQueryParam(effectiveQuery)}"
            }
        }
        val encoded = encodeQueryParam(trimmed)
        return "$scheme://arroundpoi?sourceApplication=$SOURCE_APP&keywords=$encoded&dev=0"
    }

    internal fun buildExitNaviUri(scheme: String): String {
        return "$scheme://naviExit?sourceApplication=$SOURCE_APP"
    }

    fun isBydAutoMapTarget(context: Context): Boolean {
        return findInstalledTarget(context)?.scheme == "bydautomap"
    }

    fun navigateHome(context: Context): Boolean {
        return navigate(context, Destination.HOME)
    }

    fun navigateToCompany(context: Context): Boolean {
        return navigate(context, Destination.COMPANY)
    }

    fun navigateToKeyword(context: Context, destination: String): Boolean {
        val dest = destination.trim()
        if (dest.isEmpty()) return false
        val target = findInstalledTarget(context) ?: run {
            FileLogger.w(TAG, "No supported AMap package is installed for keyword navigation")
            return false
        }
        val uri = buildKeywordNaviUri(target.scheme, dest)
        return launchUri(context, target, uri, logLabel = "keyword_navi:$dest", fallbackToApp = true)
    }

    fun searchNearby(context: Context, keyword: String): Boolean {
        val query = keyword.trim()
        if (query.isEmpty()) return false
        val target = findInstalledTarget(context) ?: run {
            FileLogger.w(TAG, "No supported AMap package is installed for nearby search")
            return false
        }
        val uri = buildSearchNearbyUri(target.scheme, query)
        return launchUri(context, target, uri, logLabel = "search_nearby:$query", fallbackToApp = true)
    }

    fun exitNavigation(context: Context): Boolean {
        val target = findInstalledTarget(context) ?: run {
            FileLogger.w(TAG, "No supported AMap package is installed for exit navigation")
            return false
        }
        val uri = buildExitNaviUri(target.scheme)
        return launchUri(context, target, uri, logLabel = "exit_navi", fallbackToApp = false)
    }

    private fun findInstalledTarget(context: Context): MapTarget? {
        return mapTargets.firstOrNull {
            context.packageManager.getLaunchIntentForPackage(it.packageName) != null
        }
    }

    private fun navigate(context: Context, destination: Destination): Boolean {
        val target = findInstalledTarget(context) ?: run {
            FileLogger.w(TAG, "No supported AMap package is installed")
            return false
        }
        val uri = when (destination) {
            Destination.HOME -> target.homeUri
            Destination.COMPANY -> target.companyUri
        }
        return launchUri(context, target, uri, logLabel = destination.logName, fallbackToApp = true)
    }

    private fun launchUri(
        context: Context,
        target: MapTarget,
        uri: String,
        logLabel: String,
        fallbackToApp: Boolean
    ): Boolean {
        val navigationIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage(target.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        return try {
            context.startActivity(navigationIntent)
            FileLogger.i(TAG, "Sent $logLabel navigation command to ${target.packageName} uri=$uri")
            true
        } catch (error: Exception) {
            if (fallbackToApp) {
                FileLogger.e(
                    TAG,
                    "Navigation command ($logLabel) failed for ${target.packageName}; opening map instead",
                    error
                )
                launchMapFallback(context, target.packageName)
            } else {
                FileLogger.w(TAG, "Navigation command ($logLabel) unsupported on ${target.packageName}: ${error.message}")
                false
            }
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
        val scheme: String,
        val homeUri: String,
        val companyUri: String
    )
}
