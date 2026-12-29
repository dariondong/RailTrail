package dev.dariondong.railtrail.data

import android.content.Context
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** In-app updater that checks the public GitHub Releases feed and verifies the APK checksum. */
object AppUpdate {
    private const val REPO = "dariondong/RailTrail"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val UA = "RailTrail-Android"

    data class Info(
        val version: String,
        val tag: String,
        val notes: String,
        val apkUrl: String,
        val shaUrl: String?,
        val size: Long,
    )

    suspend fun check(currentVersion: String): Result<Info?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = open(API, "application/vnd.github+json")
            val body = try {
                if (conn.responseCode !in 200..299) error("GitHub HTTP ${conn.responseCode}")
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val obj = JsonParser.parseString(body).asJsonObject
            val tag = obj.get("tag_name")?.asString.orEmpty()
            val version = tag.removePrefix("v")
            if (version.isBlank() || compareVersions(version, currentVersion) <= 0) return@runCatching null
            val assets = obj.getAsJsonArray("assets")?.mapNotNull { it.asJsonObject } ?: emptyList()
            val apk = assets.firstOrNull { it.get("name")?.asString?.endsWith(".apk") == true }
                ?: error("Release 中没有 APK")
            val apkName = apk.get("name")?.asString.orEmpty()
            val sha = assets.firstOrNull { it.get("name")?.asString == "$apkName.sha256" }
            Info(
                version = version,
                tag = tag,
                notes = obj.get("body")?.asString.orEmpty().trim(),
                apkUrl = apk.get("browser_download_url")?.asString.orEmpty(),
                shaUrl = sha?.get("browser_download_url")?.asString,
                size = apk.get("size")?.asLong ?: 0L,
            )
        }
    }

    suspend fun download(
        context: Context,
        info: Info,
        onProgress: (done: Long, total: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "update").apply { mkdirs() }
            val file = File(dir, "RailTrail-${info.version}.apk")
            val sha = info.shaUrl?.let { readText(it) }
                ?.trim()?.split(Regex("\\s+"))?.firstOrNull()
                ?.takeIf { Regex("[0-9a-fA-F]{64}").matches(it) }
            if (file.isFile && sha != null && sha256(file).equals(sha, ignoreCase = true)) {
                onProgress(file.length(), file.length())
                return@runCatching file
            }
            val part = File(dir, file.name + ".part")
            val conn = open(info.apkUrl, "application/octet-stream")
            try {
                if (conn.responseCode !in 200..299) error("下载 HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.size
                var done = 0L
                var last = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (done - last >= 256 * 1024) {
                                last = done
                                onProgress(done, total)
                            }
                        }
                    }
                }
                onProgress(done, total)
            } finally {
                conn.disconnect()
            }
            if (sha != null && !sha256(part).equals(sha, ignoreCase = true)) {
                part.delete()
                error("APK 校验失败")
            }
            if (file.exists()) file.delete()
            if (!part.renameTo(file)) error("无法保存更新包")
            file
        }
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        var current = url
        repeat(5) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", UA)
            }
            conn.connect()
            if (conn.responseCode in 301..308) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (!next.isNullOrBlank()) {
                    current = if (next.startsWith("http")) next else URL(URL(current), next).toString()
                    return@repeat
                }
            }
            return conn
        }
        error("重定向次数过多")
    }

    private fun readText(url: String): String {
        val conn = open(url, "application/octet-stream")
        return try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun compareVersions(a: String, b: String): Int {
        val x = Regex("\\d+").findAll(a).mapNotNull { it.value.toIntOrNull() }.toList()
        val y = Regex("\\d+").findAll(b).mapNotNull { it.value.toIntOrNull() }.toList()
        val n = maxOf(x.size, y.size)
        for (i in 0 until n) {
            val d = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return 0
    }
}
