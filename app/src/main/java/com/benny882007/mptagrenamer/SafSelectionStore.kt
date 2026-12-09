package com.benny882007.mptagrenamer

import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONException

/** Persists SAF selections; actual access is governed by ContentResolver URI grants. */
class SafSelectionStore(
    private val preferences: SharedPreferences
) {
    fun loadSelectedFileUris(): List<Uri> {
        val encoded = preferences.getString(KEY_SELECTED_FILES, null) ?: return emptyList()
        return try {
            val array = JSONArray(encoded)
            (0 until array.length()).mapNotNull { index ->
                try {
                    Uri.parse(array.getString(index))
                } catch (_: JSONException) {
                    null
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun saveSelectedFileUris(uris: List<Uri>) {
        val array = JSONArray()
        uris.forEach { array.put(it.toString()) }
        preferences.edit().putString(KEY_SELECTED_FILES, array.toString()).apply()
    }

    fun loadTreeUri(): Uri? =
        preferences.getString(KEY_TREE_URI, null)?.let { Uri.parse(it) }

    fun saveTreeUri(uri: Uri?) {
        val editor = preferences.edit()
        if (uri == null) {
            editor.remove(KEY_TREE_URI)
        } else {
            editor.putString(KEY_TREE_URI, uri.toString())
        }
        editor.apply()
    }

    private companion object {
        const val KEY_SELECTED_FILES = "selected_file_uris"
        const val KEY_TREE_URI = "tree_uri"
    }
}
