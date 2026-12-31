package com.brahmadeo.supertonic.tts

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class HuggingFaceToken(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "huggingface.token"))
    private val alias = "aborgue.huggingface"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key() = store().getKey(alias, null) as? SecretKey

    fun exists() = file.baseFile.isFile

    fun save(value: String) {
        require(value.isNotBlank() && value.all { it.code in 33..126 }) { "Invalid token format" }
        val secret = key() ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
        val encrypted = encryptToken(secret, value)
        val out = file.startWrite()
        try {
            out.write(encrypted)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun read(): String = try {
        decryptToken(checkNotNull(key()), file.readFully())
    } catch (_: Exception) {
        error("Cannot read saved token. Remove it in Setup and save it again.")
    }

    fun remove() {
        store().deleteEntry(alias)
        file.delete()
        check(!exists()) { "Could not remove token file" }
    }
}

private const val IV_SIZE = 12

internal fun encryptToken(key: SecretKey, value: String): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    check(cipher.iv.size == IV_SIZE)
    return cipher.iv + cipher.doFinal(value.toByteArray())
}

internal fun decryptToken(key: SecretKey, data: ByteArray): String {
    require(data.size > IV_SIZE + 16)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, IV_SIZE))
    return cipher.doFinal(data, IV_SIZE, data.size - IV_SIZE).decodeToString()
}
