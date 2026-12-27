package com.ncxiaofeng.queming

import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL

/**
 * 纯 Kotlin 版本比对与极简 JSON 解析核心：零 org.json / android.* 依赖，可直接 JVM 单测。
 */
object UpdateVersionParser {
    data class ReleaseInfo(
        val versionName: String,
        val changelog: String,
        val downloadUrl: String,
        val releasePageUrl: String,
        val sourceLabel: String
    )

    /** 逐数字段比对语义化版本号，忽略前导 v/V、预发布/构建后缀及非法字符。 */
    fun compareSemver(remote: String, current: String): Int {
        val a = numericSegments(remote)
        val b = numericSegments(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun numericSegments(version: String): List<Int> {
        val trimmed = version.trim()
        val noPrefix = if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            trimmed.substring(1)
        } else {
            trimmed
        }
        val core = noPrefix.substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return emptyList()
        return core.split('.').map { seg ->
            val digits = seg.takeWhile { it.isDigit() }
            digits.toIntOrNull() ?: 0
        }
    }

    /** 解析国内高速源 queming-version.json。损坏或缺少 versionName 时安全返回 null。 */
    fun parseDlManifest(json: String): ReleaseInfo? {
        if (json.isBlank()) return null
        val versionName = findStringField(json, "versionName")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val changelog = findStringField(json, "changelog")?.trim().orEmpty()
        val apkUrl = findStringField(json, "apkUrl")?.trim().orEmpty()
        val releasePageUrl = findStringField(json, "releasePageUrl")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "https://ncxiaofeng.top"
        return ReleaseInfo(
            versionName = versionName,
            changelog = changelog,
            downloadUrl = if (apkUrl.isNotEmpty()) apkUrl else releasePageUrl,
            releasePageUrl = releasePageUrl,
            sourceLabel = "国内高速源"
        )
    }

    /** 解析 GitHub Releases API latest 响应，优先取 assets 中 .apk 的直链。 */
    fun parseGitHubRelease(json: String): ReleaseInfo? {
        if (json.isBlank()) return null
        val tag = findStringField(json, "tag_name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val changelog = findStringField(json, "body")?.trim().orEmpty()
        val htmlUrl = findStringField(json, "html_url")?.trim()?.takeIf { it.isNotEmpty() }
            ?: "https://github.com/ncxiaofeng/queming/releases/latest"
        val apkUrl = findApkDownloadUrl(extractObjects(json, "assets"))
        return ReleaseInfo(
            versionName = tag,
            changelog = changelog,
            downloadUrl = if (apkUrl != null) apkUrl else htmlUrl,
            releasePageUrl = htmlUrl,
            sourceLabel = "GitHub Releases"
        )
    }

    /** 定位 "key": "string" 并解码字符串值；仅接受完整闭合的 JSON 字符串。 */
    private fun findStringField(json: String, key: String): String? {
        val needle = "\"$key\""
        var from = 0
        while (from < json.length) {
            val keyIdx = json.indexOf(needle, from)
            if (keyIdx < 0) return null
            var i = keyIdx + needle.length
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != ':') {
                from = keyIdx + needle.length
                continue
            }
            i++
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != '"') {
                from = i
                continue
            }
            return readJsonString(json, i)?.second ?: return null
        }
        return null
    }

    /** 读取 json[pos] == '"' 起的完整 JSON 字符串，返回 (结束下标+1, 解码文本)。 */
    private fun readJsonString(json: String, pos: Int): Pair<Int, String>? {
        val sb = StringBuilder()
        var i = pos + 1
        var closed = false
        while (i < json.length) {
            val c = json[i]
            if (c == '"') {
                closed = true
                i++
                break
            }
            if (c == '\\') {
                i++
                if (i >= json.length) return null
                when (val e = json[i]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 4 >= json.length) return null
                        val code = json.substring(i + 1, i + 5).toIntOrNull(16) ?: return null
                        sb.append(code.toChar())
                        i += 4
                    }
                    else -> sb.append(e)
                }
                i++
            } else {
                sb.append(c)
                i++
            }
        }
        return if (closed) i to sb.toString() else null
    }

    /** 取出数组型字段（如 assets）内的所有顶层对象文本。 */
    private fun extractObjects(json: String, arrayKey: String): List<String> {
        val needle = "\"$arrayKey\""
        var from = 0
        while (from < json.length) {
            val idx = json.indexOf(needle, from)
            if (idx < 0) return emptyList()
            var i = idx + needle.length
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != ':') {
                from = idx + needle.length
                continue
            }
            i++
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length || json[i] != '[') {
                from = i
                continue
            }
            val endArray = findMatchingBracket(json, i, '[', ']') ?: return emptyList()
            val result = mutableListOf<String>()
            var p = i + 1
            while (p < endArray) {
                if (json[p] != '{') {
                    p++
                    continue
                }
                val endObj = findMatchingBracket(json, p, '{', '}') ?: break
                result.add(json.substring(p, endObj + 1))
                p = endObj + 1
            }
            return result
        }
        return emptyList()
    }

    private fun findMatchingBracket(json: String, start: Int, open: Char, close: Char): Int? {
        var depth = 0
        var inStr = false
        var escape = false
        var i = start
        while (i < json.length) {
            val c = json[i]
            if (inStr) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inStr = false
                }
            } else {
                when (c) {
                    '"' -> inStr = true
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return null
    }

    private fun findApkDownloadUrl(assets: List<String>): String? {
        for (obj in assets) {
            val url = findStringField(obj, "browser_download_url")?.trim() ?: continue
            val path = url.substringBefore('?').substringBefore('#')
            if (path.endsWith(".apk", ignoreCase = true)) return url
        }
        return null
    }
}

/**
 * 零依赖双源检查更新：仅由用户主动触发，国内高速源优先，失败自动回退 GitHub Releases。
 */
object UpdateChecker {
    private const val DL_MANIFEST_URL = "https://dl.ncxiaofeng.top/queming-version.json"
    private const val GITHUB_LATEST_URL = "https://api.github.com/repos/ncxiaofeng/queming/releases/latest"
    private const val TIMEOUT_MS = 5000

    sealed class UpdateResult {
        data class HasUpdate(val info: UpdateVersionParser.ReleaseInfo) : UpdateResult()
        data class UpToDate(val currentVersion: String, val sourceLabel: String) : UpdateResult()
        data class Failed(val reason: String) : UpdateResult()
    }

    fun checkAsync(currentVersion: String, onResult: (UpdateResult) -> Unit) {
        Thread {
            val result = try {
                val dlRaw = fetch(DL_MANIFEST_URL)
                val dlInfo = dlRaw?.let { UpdateVersionParser.parseDlManifest(it) }
                if (dlInfo != null) {
                    evaluate(dlInfo, currentVersion)
                } else {
                    val ghRaw = fetch(GITHUB_LATEST_URL)
                    val ghInfo = ghRaw?.let { UpdateVersionParser.parseGitHubRelease(it) }
                    if (ghInfo != null) {
                        evaluate(ghInfo, currentVersion)
                    } else {
                        UpdateResult.Failed("国内高速源与 GitHub Releases 均不可用，请稍后重试")
                    }
                }
            } catch (t: Throwable) {
                UpdateResult.Failed("检查更新失败：${t.message ?: "网络异常"}")
            }
            deliver(onResult, result)
        }.apply { isDaemon = true }.start()
    }

    private fun evaluate(info: UpdateVersionParser.ReleaseInfo, currentVersion: String): UpdateResult =
        if (UpdateVersionParser.compareSemver(info.versionName, currentVersion) > 0) {
            UpdateResult.HasUpdate(info)
        } else {
            UpdateResult.UpToDate(currentVersion, info.sourceLabel)
        }

    private fun fetch(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "Queming-Android")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { it.bufferedReader(Charsets.UTF_8).readText() }
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun deliver(onResult: (UpdateResult) -> Unit, result: UpdateResult) {
        try {
            Handler(Looper.getMainLooper()).post { onResult(result) }
        } catch (_: Throwable) {
            onResult(result)
        }
    }
}
