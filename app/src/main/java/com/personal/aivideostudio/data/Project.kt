package com.personal.aivideostudio.data

import org.json.JSONArray
import org.json.JSONObject

/** A locally stored project draft. */
data class Project(
    val id: String,
    val title: String,
    val durationMs: Long,
    val createdAt: Long,
    val editedAt: Long,
    val mediaUris: List<String>,
    val thumbnailPath: String?,
    val editorStateJson: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("durationMs", durationMs)
        put("createdAt", createdAt)
        put("editedAt", editedAt)
        put("mediaUris", JSONArray(mediaUris))
        put("thumbnailPath", thumbnailPath ?: JSONObject.NULL)
        put("editorStateJson", editorStateJson ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(o: JSONObject): Project {
            val uris = ArrayList<String>()
            val arr = o.optJSONArray("mediaUris")
            if (arr != null) {
                for (i in 0 until arr.length()) uris.add(arr.getString(i))
            }
            return Project(
                id = o.getString("id"),
                title = o.getString("title"),
                durationMs = o.optLong("durationMs", 0L),
                createdAt = o.optLong("createdAt", 0L),
                editedAt = o.optLong("editedAt", 0L),
                mediaUris = uris,
                thumbnailPath = if (o.isNull("thumbnailPath")) null else o.getString("thumbnailPath"),
                editorStateJson = if (o.isNull("editorStateJson") || !o.has("editorStateJson")) null else o.optString("editorStateJson", null)
            )
        }
    }
}
