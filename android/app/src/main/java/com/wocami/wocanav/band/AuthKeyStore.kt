package com.wocami.wocanav.band

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.wocami.wocanav.protocol.hexToBytes
import com.wocami.wocanav.protocol.toHex
import java.security.KeyStore
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the band's auth key encrypted with an Android Keystore key. Nothing leaves the phone. */
class AuthKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("band", Context.MODE_PRIVATE)

    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun save(key: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val blob = cipher.iv + cipher.doFinal(key)
        prefs.edit().putString(PREF, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    fun load(): ByteArray? {
        val blob = prefs.getString(PREF, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, blob, 0, 12))
            cipher.doFinal(blob, 12, blob.size - 12)
        }.getOrNull()
    }

    fun clear() = prefs.edit().remove(PREF).apply()

    /** Masked form for display: first 4 and last 4 hex characters. */
    fun masked(): String? = load()?.toHex()?.let { it.take(4) + "…" + it.takeLast(4) }

    companion object {
        private const val ALIAS = "wocanav_band_key"
        private const val PREF = "auth_key"

        private val KEY_REGEX = Regex("\"?encryptKey\"?\\s*[:=]\\s*\"?([0-9a-fA-F]{32})\\b")

        /** Accepts 32 hex chars, optionally with a 0x prefix. */
        fun parseKey(text: String): ByteArray? {
            val s = text.trim().removePrefix("0x").removePrefix("0X")
            if (!Regex("^[0-9a-fA-F]{32}$").matches(s)) return null
            return s.hexToBytes()
        }

        /**
         * Reads a Mi Fitness log export (.zip) and returns the distinct auth keys found in its
         * "encryptKey" fields. Normally there is exactly one per paired band.
         */
        fun keysFromLogZip(context: Context, uri: Uri): List<String> {
            val found = LinkedHashSet<String>()
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (!entry.isDirectory) {
                            zip.bufferedReader(Charsets.UTF_8).let { reader ->
                                // Do not close the reader: that would close the zip stream.
                                var line = reader.readLine()
                                while (line != null) {
                                    KEY_REGEX.findAll(line).forEach { found += it.groupValues[1].lowercase() }
                                    line = reader.readLine()
                                }
                            }
                        }
                    }
                }
            }
            return found.toList()
        }
    }
}
