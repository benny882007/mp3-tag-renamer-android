package com.benny882007.mptagrenamer

import android.content.SharedPreferences
import android.net.Uri
import com.benny882007.mptagrenamer.core.metadata.LegacyCharsetCatalog
import java.nio.charset.Charset

/**
 * Stores a profile default and optional per-file overrides.
 * A null profile value means the ID3v1 format default (ISO-8859-1) is used.
 * A null per-file override means inherit the profile setting.
 */
class LegacyCharsetSettingsStore(
    private val preferences: SharedPreferences
) {
    fun loadProfileDefaultCharsetName(): String? =
        preferences.getString(KEY_PROFILE_DEFAULT, null)
            ?.takeIf { LegacyCharsetCatalog.resolve(it) != null }

    fun saveProfileDefaultCharsetName(name: String?) {
        require(name == null || LegacyCharsetCatalog.resolve(name) != null) {
            "Unknown charset: $name"
        }
        val editor = preferences.edit()
        if (name == null) editor.remove(KEY_PROFILE_DEFAULT)
        else editor.putString(KEY_PROFILE_DEFAULT, name)
        editor.apply()
    }

    fun loadFileOverride(uri: Uri): String? =
        preferences.getString(fileOverrideKey(uri), null)
            ?.takeIf { LegacyCharsetCatalog.resolve(it) != null }

    fun saveFileOverride(uri: Uri, name: String?) {
        require(name == null || LegacyCharsetCatalog.resolve(name) != null) {
            "Unknown charset: $name"
        }
        val editor = preferences.edit()
        if (name == null) editor.remove(fileOverrideKey(uri))
        else editor.putString(fileOverrideKey(uri), name)
        editor.apply()
    }

    fun charsetNameFor(uri: Uri): String? =
        loadFileOverride(uri) ?: loadProfileDefaultCharsetName()

    fun charsetFor(uri: Uri): Charset? =
        charsetNameFor(uri)?.let(LegacyCharsetCatalog::resolve)

    private fun fileOverrideKey(uri: Uri): String = KEY_FILE_OVERRIDE_PREFIX + uri.toString()

    private companion object {
        const val KEY_PROFILE_DEFAULT = "id3v1_profile_default_charset"
        const val KEY_FILE_OVERRIDE_PREFIX = "id3v1_file_override:"
    }
}
