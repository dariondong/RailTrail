package dev.dariondong.railtrail.data

import android.content.Context
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Downloads the current public timetable snapshot into the app's private
 * storage. The bundled assets remain the fallback if the user never updates.
 */
object DataUpdater {
    const val SOURCE = "https://linkboyx.github.io/railway-panorama/data/"

    private val SOURCES = listOf(
        SOURCE,
        "https://raw.githubusercontent.com/linkboyx/railway-panorama/main/web/data/",
    )

    private val CORE_FILES = listOf("meta.json", "network.json", "stations.json", "trains.json", "paths.json")
    private val BASEMAP_FILES = listOf(
        "land.json", "provinces.json", "lakes.json", "rivers.json",
        "province-lines.json", "nation-line.json", "dashline.json",
        "cities.json", "province-labels.json", "country-outline.json",
    )

    data class RemoteMeta(val generatedAt: String, val dates: List<String>)

    data class UpdateResult(val model: Model, val basemap: Basemap, val generatedAt: String)

    fun fetchMeta(): RemoteMeta {
        var lastError: Exception? = null
        for (base in SOURCES) {
            try {
                val text = readText(base + "meta.json")
                val root = JsonParser.parseString(text).asJsonObject
                val dates = root.getAsJsonArray("dates")?.map { it.asString } ?: emptyList()
                if (dates.isEmpty()) throw IOException("数据源缺少日期范围")
                return RemoteMeta(root.get("generatedAt")?.asString ?: "", dates)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IOException("无法连接数据更新源：${lastError?.message ?: "网络错误"}")
    }

    fun isNewer(remoteGeneratedAt: String, currentGeneratedAt: String): Boolean {
        if (remoteGeneratedAt.isBlank()) return false
        if (currentGeneratedAt.isBlank()) return true
        return try {
            Instant.parse(remoteGeneratedAt).isAfter(Instant.parse(currentGeneratedAt))
        } catch (_: Exception) {
            remoteGeneratedAt > currentGeneratedAt
        }
    }

    /**
     * Downloads all required files, validates them by loading a new model, and
     * only then swaps them into [filesDir]/data. Any failure leaves the previous
     * data untouched.
     */
    fun downloadAndInstall(context: Context, onProgress: (String) -> Unit): UpdateResult {
        val temp = File(context.filesDir, "data-update")
        temp.deleteRecursively()
        if (!temp.mkdirs()) throw IOException("无法创建数据更新目录")
        val files = CORE_FILES + BASEMAP_FILES.map { "basemap/$it" }
        try {
            files.forEachIndexed { index, name ->
                onProgress("正在下载最新数据 ${index + 1}/${files.size}…")
                downloadFileFromAnySource(name, File(temp, name))
            }
            onProgress("正在校验新数据…")
            val model = loadModelFrom(temp)
            val basemap = loadBasemapFrom(temp)
            if (model.trains.isEmpty() || model.stations.isEmpty() || model.dates.isEmpty()) {
                throw IOException("新数据内容不完整")
            }
            if (model.meta.version != 1) throw IOException("暂不支持该数据版本")
            install(context, temp)
            return UpdateResult(model, basemap, model.meta.generatedAt)
        } catch (e: Exception) {
            temp.deleteRecursively()
            throw e
        }
    }

    private fun loadModelFrom(dir: File): Model {
        val open: (String) -> java.io.InputStream = { name ->
            val f = File(dir, name)
            if (!f.isFile) throw IOException("新数据缺少 $name")
            f.inputStream()
        }
        return DataLoader.loadModel(open)
    }

    private fun loadBasemapFrom(dir: File): Basemap {
        val open: (String) -> java.io.InputStream = { name ->
            val f = File(dir, name)
            if (!f.isFile) throw IOException("新数据缺少 $name")
            f.inputStream()
        }
        return BasemapLoader.load(open)
    }

    private fun install(context: Context, temp: File) {
        val target = File(context.filesDir, "data")
        val backup = File(context.filesDir, "data-old")
        backup.deleteRecursively()
        if (target.exists() && !target.renameTo(backup)) {
            throw IOException("无法备份旧数据")
        }
        if (!temp.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            throw IOException("无法安装新数据")
        }
        backup.deleteRecursively()
    }

    private fun downloadFileFromAnySource(name: String, dest: File) {
        var lastError: Exception? = null
        for (base in SOURCES) {
            try {
                downloadFile(base + name, dest)
                return
            } catch (e: Exception) {
                lastError = e
                if (dest.exists()) dest.delete()
            }
        }
        throw IOException("无法下载 ${name}：${lastError?.message ?: "网络错误"}")
    }

    private fun downloadFile(url: String, dest: File) {
        dest.parentFile?.mkdirs()
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Cache-Control", "no-cache")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("下载失败 HTTP $code")
            val expected = conn.contentLengthLong
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                    }
                }
            }
            if (expected > 0 && dest.length() != expected) {
                throw IOException("下载内容不完整：${dest.name}")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun readText(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Cache-Control", "no-cache")
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("数据源 HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
