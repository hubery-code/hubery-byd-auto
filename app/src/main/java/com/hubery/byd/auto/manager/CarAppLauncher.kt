package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import com.hubery.byd.auto.util.FileLogger
import kotlin.math.abs

data class InstalledApp(
    val packageName: String,
    val label: String
)

data class AppLaunchResult(
    val ok: Boolean,
    val matchedApp: InstalledApp?,
    val message: String
)

/**
 * Resolves and launches installed head-unit apps by label, alias, or package name.
 */
object CarAppLauncher {
    private const val TAG = "CarAppLauncher"

    private val COMMON_SUFFIXES = listOf(
        "车机版",
        "车载版",
        "app",
        "软件",
        "应用",
        "hd",
        "tv",
        "版"
    )

    internal val ALIAS_TO_PACKAGES: Map<String, List<String>> = mapOf(
        "汽水音乐" to listOf("com.luna.music.car", "com.luna.music"),
        "汽水" to listOf("com.luna.music.car", "com.luna.music"),
        "酷我音乐" to listOf("cn.kuwo.kwmusiccar", "cn.kuwo.player"),
        "酷我" to listOf("cn.kuwo.kwmusiccar", "cn.kuwo.player"),
        "酷狗音乐" to listOf("com.kugou.android.auto", "com.kugou.android"),
        "酷狗" to listOf("com.kugou.android.auto", "com.kugou.android"),
        "qq音乐" to listOf("com.tencent.qqmusiccar", "com.tencent.qqmusic"),
        "企鹅音乐" to listOf("com.tencent.qqmusiccar", "com.tencent.qqmusic"),
        "网易云音乐" to listOf("com.netease.cloudmusic.iot", "com.netease.cloudmusic"),
        "网易云" to listOf("com.netease.cloudmusic.iot", "com.netease.cloudmusic"),
        "高德地图" to listOf(
            "com.byd.automap",
            "com.byd.launchermap",
            "com.byd.naviauto",
            "com.autonavi.amapauto",
            "com.autonavi.minimap"
        ),
        "高德" to listOf(
            "com.byd.automap",
            "com.byd.launchermap",
            "com.byd.naviauto",
            "com.autonavi.amapauto",
            "com.autonavi.minimap"
        ),
        "导航" to listOf(
            "com.byd.automap",
            "com.byd.launchermap",
            "com.byd.naviauto",
            "com.autonavi.amapauto",
            "com.autonavi.minimap"
        ),
        "地图" to listOf(
            "com.byd.automap",
            "com.byd.launchermap",
            "com.byd.naviauto",
            "com.autonavi.amapauto",
            "com.autonavi.minimap"
        ),
        "微信" to listOf("com.tencent.mm", "com.tencent.wecarflow"),
        "b站" to listOf("tv.danmaku.bili", "com.xiaodianshi.tv.yst"),
        "哔哩哔哩" to listOf("tv.danmaku.bili", "com.xiaodianshi.tv.yst"),
        "bilibili" to listOf("tv.danmaku.bili", "com.xiaodianshi.tv.yst"),
        "抖音" to listOf("com.ss.android.ugc.aweme"),
        "极空间" to listOf("com.zentraedi.zspace.tv", "com.zspace.app"),
        "车辆设置" to listOf("com.byd.carsettings"),
        "车控设置" to listOf("com.byd.carsettings"),
        "系统设置" to listOf("com.byd.systemsettings", "com.android.settings", "com.byd.carsettings"),
        "设置" to listOf("com.byd.systemsettings", "com.android.settings", "com.byd.carsettings"),
        "360全景" to listOf("com.byd.avc"),
        "全景影像" to listOf("com.byd.avc"),
        "360" to listOf("com.byd.avc"),
        "媒体中心" to listOf("com.byd.mediacenter"),
        "收音机" to listOf("com.byd.mediacenter"),
        "蓝牙音乐" to listOf("com.byd.mediacenter"),
        "应用市场" to listOf("com.byd.appstore"),
        "应用商店" to listOf("com.byd.appstore"),
        "文件管理" to listOf("com.byd.filemanager"),
        "浏览器" to listOf("com.android.browser", "com.byd.browser")
    )

    internal fun normalizeName(raw: String): String {
        return raw.trim()
            .lowercase()
            .replace(Regex("\\s+"), "")
    }

    internal fun stripCommonSuffix(normalized: String): String {
        var current = normalized
        var changed = true
        while (changed) {
            changed = false
            for (suffix in COMMON_SUFFIXES) {
                if (current.endsWith(suffix) && current.length > suffix.length) {
                    current = current.removeSuffix(suffix)
                    changed = true
                    break
                }
            }
        }
        return current.ifEmpty { normalized }
    }

    fun resolveApp(query: String, installedApps: List<InstalledApp>): InstalledApp? {
        val rawTrimmed = query.trim()
        if (rawTrimmed.isEmpty() || installedApps.isEmpty()) return null

        val queryNorm = normalizeName(rawTrimmed)
        val queryCore = stripCommonSuffix(queryNorm)

        // 1. Exact package name match (case-insensitive)
        installedApps.firstOrNull { it.packageName.equals(rawTrimmed, ignoreCase = true) }
            ?.let { return it }

        // 2. Exact normalized label match
        installedApps.firstOrNull { normalizeName(it.label) == queryNorm }
            ?.let { return it }

        // 3. Alias mapping match in candidate package priority order
        val aliasCandidates = ALIAS_TO_PACKAGES[queryNorm] ?: ALIAS_TO_PACKAGES[queryCore]
        if (aliasCandidates != null) {
            val byPackage = installedApps.associateBy { it.packageName.lowercase() }
            for (pkg in aliasCandidates) {
                byPackage[pkg.lowercase()]?.let { return it }
            }
        }

        // 4. Exact label match after stripping common suffixes
        installedApps.firstOrNull { stripCommonSuffix(normalizeName(it.label)) == queryCore }
            ?.let { return it }

        // 5. Substring match, preferring closest length
        val containsMatches = installedApps.filter { app ->
            val labelNorm = normalizeName(app.label)
            val labelCore = stripCommonSuffix(labelNorm)
            (queryCore.isNotEmpty() && labelNorm.contains(queryCore)) ||
                (queryCore.length >= 2 && labelCore.isNotEmpty() && queryCore.contains(labelCore))
        }
        return containsMatches.minByOrNull { app ->
            val labelCore = stripCommonSuffix(normalizeName(app.label))
            abs(labelCore.length - queryCore.length)
        }
    }

    fun suggestSimilarApps(
        query: String,
        installedApps: List<InstalledApp>,
        limit: Int = 3
    ): List<InstalledApp> {
        val queryCore = stripCommonSuffix(normalizeName(query))
        if (queryCore.isEmpty() || installedApps.isEmpty() || limit <= 0) return emptyList()

        val queryChars = queryCore.toSet()
        return installedApps.mapNotNull { app ->
            val labelNorm = normalizeName(app.label)
            val labelCore = stripCommonSuffix(labelNorm)
            if (labelCore.isEmpty()) return@mapNotNull null

            val longestSubstr = longestCommonSubstringLength(queryCore, labelCore)
            val overlap = queryChars.count { it in labelCore }
            val score = longestSubstr * 10 + overlap
            if (longestSubstr >= 2 || (queryCore.length == 1 && overlap >= 1) || overlap >= 2) {
                app to score
            } else {
                null
            }
        }
            .sortedWith(compareByDescending<Pair<InstalledApp, Int>> { it.second }
                .thenBy { abs(normalizeName(it.first.label).length - queryCore.length) })
            .map { it.first }
            .distinctBy { it.packageName }
            .take(limit)
    }

    private fun longestCommonSubstringLength(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        var best = 0
        val prev = IntArray(b.length + 1)
        for (i in 1..a.length) {
            val curr = IntArray(b.length + 1)
            for (j in 1..b.length) {
                if (a[i - 1] == b[j - 1]) {
                    curr[j] = prev[j - 1] + 1
                    if (curr[j] > best) best = curr[j]
                }
            }
            curr.copyInto(prev)
        }
        return best
    }

    fun launchAppByName(context: Context, rawQuery: String): AppLaunchResult {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return AppLaunchResult(false, null, "请告诉我需要打开的应用名称")
        }

        val installedApps = collectLaunchableApps(context, query)
        val matched = resolveApp(query, installedApps)
        if (matched == null) {
            val suggestions = suggestSimilarApps(query, installedApps, limit = 3)
            val msg = if (suggestions.isNotEmpty()) {
                "车机上未找到「$query」应用，相近应用有：${suggestions.joinToString("、") { it.label }}"
            } else {
                "车机上未找到「$query」应用"
            }
            FileLogger.w(TAG, "launchAppByName not found query=$query suggestions=${suggestions.map { it.label }}")
            return AppLaunchResult(false, null, msg)
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(matched.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ?: return AppLaunchResult(false, matched, "应用「${matched.label}」暂时无法启动")

        return try {
            context.startActivity(launchIntent)
            FileLogger.i(TAG, "launchAppByName query=$query matched=${matched.label}(${matched.packageName})")
            AppLaunchResult(true, matched, "已打开${matched.label}")
        } catch (error: Exception) {
            FileLogger.e(TAG, "launchAppByName failed pkg=${matched.packageName}", error)
            AppLaunchResult(false, matched, "打开「${matched.label}」失败：${error.message ?: "未知错误"}")
        }
    }

    /**
     * 只做匹配、不启动，供端侧兜底判断“这句话是不是在说一个已安装应用”。
     */
    fun resolveLaunchableApp(context: Context, rawQuery: String): InstalledApp? {
        val query = rawQuery.trim()
        if (query.isEmpty()) return null
        return resolveApp(query, collectLaunchableApps(context, query))
    }

    private fun collectLaunchableApps(context: Context, query: String): List<InstalledApp> {
        val pm = context.packageManager
        val launchableMap = linkedMapOf<String, InstalledApp>()

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching { pm.queryIntentActivities(launcherIntent, 0) }
            .getOrElse { error ->
                FileLogger.e(TAG, "queryIntentActivities failed", error)
                emptyList()
            }
        for (resolveInfo in activities) {
            val pkg = resolveInfo.activityInfo?.packageName?.takeIf { it.isNotBlank() } ?: continue
            if (!launchableMap.containsKey(pkg)) {
                val label = runCatching { resolveInfo.loadLabel(pm).toString().trim() }
                    .getOrDefault("")
                    .ifEmpty { pkg }
                launchableMap[pkg] = InstalledApp(packageName = pkg, label = label)
            }
        }

        // Fallback: include alias candidate packages that have a launch intent even without CATEGORY_LAUNCHER.
        val queryNorm = normalizeName(query)
        val queryCore = stripCommonSuffix(queryNorm)
        val aliasCandidates = ALIAS_TO_PACKAGES[queryNorm] ?: ALIAS_TO_PACKAGES[queryCore]
        aliasCandidates?.forEach { pkg ->
            if (!launchableMap.containsKey(pkg)) {
                val hasLaunch = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
                if (hasLaunch) {
                    val label = runCatching {
                        val info = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(info).toString().trim()
                    }.getOrDefault("").ifEmpty { query }
                    launchableMap[pkg] = InstalledApp(packageName = pkg, label = label)
                }
            }
        }

        return launchableMap.values.toList()
    }
}
