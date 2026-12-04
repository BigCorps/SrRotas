package com.srrotas.app

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Index only new private saves. No Gallery scan, prefix matching or legacy inference. */
object PrivateScreenshotIndexV1 {
    private const val PREFS = "private_screenshot_index_v1"
    @Synchronized fun saved(context: Context, fullOfferId: String, file: File, sha256: String? = null) {
        val prefs = context.getSharedPreferences(PREFS,0)
        val index = runCatching { JSONObject(prefs.getString("index","{}")) }.getOrDefault(JSONObject())
        val previous = index.optJSONObject(fullOfferId)
        if (previous == null || findFile(context, previous.optString("name")) == null) {
            index.put(fullOfferId, if (sha256 == null) file.name else JSONObject().put("name", file.name).put("sha256", sha256))
        }
        val dir = File(context.filesDir,"private-offer-captures")
        index.keys().asSequence().toList().forEach { key ->
            if (!File(dir, fileName(index, key)).isFile || fileName(index, key).isBlank()) index.remove(key)
        }
        while(index.length() > 30) index.remove(index.keys().next())
        prefs.edit().putString("index",index.toString()).apply()
    }
    private fun read(context: Context) =
        JSONObject(context.getSharedPreferences(PREFS, 0).getString("index", "{}"))

    private fun fileName(index: JSONObject, key: String) =
        index.optJSONObject(key)?.optString("name") ?: (index.opt(key) as? String).orEmpty()

    private fun findFile(context: Context, name: String): File? {
        if (name.isBlank() || '/' in name || '\\' in name) return null
        val dir = File(context.filesDir, "private-offer-captures").canonicalFile
        return File(dir, name).canonicalFile.takeIf { it.parentFile == dir && it.isFile }
    }

    @Synchronized fun resolve(context: Context, fullOfferId: String): File? = runCatching {
        findFile(context, fileName(read(context), fullOfferId))
    }.getOrNull()

    internal data class VerifiedEntry(val file: File, val sha256: String)

    @Synchronized internal fun verified(context: Context, fullOfferId: String): VerifiedEntry? = runCatching {
        val row = read(context).optJSONObject(fullOfferId) ?: return null
        val sha = row.optString("sha256").takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return null
        val file = findFile(context, row.optString("name")) ?: return null
        VerifiedEntry(file, sha)
    }.getOrNull()

    fun clear(context: Context) { context.getSharedPreferences(PREFS,0).edit().remove("index").apply() }
}
