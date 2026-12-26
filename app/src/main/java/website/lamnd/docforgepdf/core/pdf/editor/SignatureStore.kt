package website.lamnd.docforgepdf.core.pdf.editor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Lightweight JSON storage for reusable user signatures inside app-private filesDir. */
object SignatureStore {

    private const val FILE_NAME = "docforge_signatures.json"

    private fun storeFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    suspend fun loadAll(context: Context): List<SavedSignature> = withContext(Dispatchers.IO) {
        val file = storeFile(context)
        if (!file.exists()) return@withContext emptyList()
        try {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val strokesJson = obj.optJSONArray("strokes") ?: return@mapNotNull null
                val strokes = (0 until strokesJson.length()).mapNotNull { si ->
                    val sArr = strokesJson.optJSONArray(si) ?: return@mapNotNull null
                    (0 until sArr.length()).mapNotNull { pi ->
                        val pArr = sArr.optJSONArray(pi) ?: return@mapNotNull null
                        if (pArr.length() < 2) return@mapNotNull null
                        NormalizedPoint(pArr.getDouble(0).toFloat(), pArr.getDouble(1).toFloat())
                    }
                }
                SavedSignature(
                    id = obj.getString("id"),
                    name = obj.optString("name", "Chữ ký"),
                    strokes = strokes,
                    aspectRatio = obj.optDouble("aspectRatio", 2.5).toFloat().coerceIn(0.5f, 6f),
                    defaultColorArgb = obj.optInt("defaultColorArgb", 0xFF111827.toInt()),
                    createdAt = obj.optLong("createdAt", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun save(context: Context, signature: SavedSignature): List<SavedSignature> =
        withContext(Dispatchers.IO) {
            val updated = listOf(signature) + loadAll(context).filterNot { it.id == signature.id }
            persist(context, updated)
            updated
        }

    suspend fun delete(context: Context, id: String): List<SavedSignature> =
        withContext(Dispatchers.IO) {
            val updated = loadAll(context).filterNot { it.id == id }
            persist(context, updated)
            updated
        }

    private fun persist(context: Context, list: List<SavedSignature>) {
        val array = JSONArray()
        for ((id, name, strokes, aspectRatio, defaultColorArgb, createdAt) in list) {
            val strokesJson = JSONArray()
            for (stroke in strokes) {
                val sArr = JSONArray()
                for ((x, y) in stroke) {
                    sArr.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
                }
                strokesJson.put(sArr)
            }
            array.put(
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("strokes", strokesJson)
                    .put("aspectRatio", aspectRatio.toDouble())
                    .put("defaultColorArgb", defaultColorArgb)
                    .put("createdAt", createdAt)
            )
        }
        storeFile(context).writeText(array.toString())
    }
}
