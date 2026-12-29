package dev.dariondong.railtrail.data

import android.content.Context
import android.net.Uri
import java.io.File

object ProfileStore {
    private const val PREFS = "railtrail_profile"
    const val DEFAULT_NAME = "乘客"

    fun loadName(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("name", DEFAULT_NAME)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME

    fun saveName(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("name", name).apply()
    }

    fun avatarFile(context: Context): File = File(context.filesDir, "profile_avatar.img")

    fun saveAvatar(context: Context, uri: Uri): Boolean {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return false
            input.use { src ->
                avatarFile(context).outputStream().use { dst -> src.copyTo(dst) }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearAvatar(context: Context) {
        runCatching { avatarFile(context).delete() }
    }
}
