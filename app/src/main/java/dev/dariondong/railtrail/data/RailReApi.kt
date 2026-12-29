package dev.dariondong.railtrail.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class RailReRun(
    @SerializedName("date") val date: String? = null,
    @SerializedName("emu_no") val emuNo: String? = null,
    @SerializedName("train_no") val trainNo: String? = null,
)

/** Optional online lookup backed by rail.re's public train/EMU assignment API. */
object RailReApi {
    private const val BASE = "https://api.rail.re"
    private val gson = Gson()
    private val trainCache = ConcurrentHashMap<String, List<RailReRun>>()
    private val emuCache = ConcurrentHashMap<String, List<RailReRun>>()

    suspend fun trainHistory(train: String): Result<List<RailReRun>> {
        val key = train.trim()
        trainCache[key]?.let { return Result.success(it) }
        return fetch("$BASE/train/${encode(key)}")
            .onSuccess { trainCache[key] = it }
    }

    suspend fun emuRuns(emu: String): Result<List<RailReRun>> {
        val key = emu.trim()
        emuCache[key]?.let { return Result.success(it) }
        return fetch("$BASE/emu/${encode(key)}")
            .onSuccess { emuCache[key] = it }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    private suspend fun fetch(url: String): Result<List<RailReRun>> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "RailTrail/2.0 (Android)")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("HTTP $code")
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val rows = gson.fromJson(text, Array<RailReRun>::class.java)?.toList() ?: emptyList()
                rows
            } finally {
                conn.disconnect()
            }
        }
    }
}
