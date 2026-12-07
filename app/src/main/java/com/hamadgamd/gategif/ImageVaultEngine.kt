package com.hamadgamd.gategif

import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * خزنة الصور المرنة في GateGif:
 * تتيح لك حفظ أي صورة إما (مقفولة برقم سري) أو (مفتوحة بدون قفل)
 * مع إمكانية قفل الصورة المفتوحة أو فتح الصورة المقفولة في أي وقت.
 */
class ImageVaultEngine(private val context: Context) {

    private val prefs = context.getSharedPreferences("GitGif_ImageVault", Context.MODE_PRIVATE)

    data class VaultPhotoItem(
        val id: String,
        val label: String,
        val filePath: String,
        val isLocked: Boolean,
        val createdAt: Long
    )

    private fun getVaultFolder(): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
            "GitGif_Vault"
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun hasPin(): Boolean = !prefs.getString("vault_pin_hash", null).isNullOrEmpty()

    fun setOrChangePin(newPin: String): Boolean {
        val clean = newPin.trim()
        if (clean.length < 4) return false
        prefs.edit().putString("vault_pin_hash", sha256Hex(clean)).apply()
        return true
    }

    fun verifyPin(pin: String): Boolean {
        val savedHash = prefs.getString("vault_pin_hash", null) ?: return false
        return savedHash == sha256Hex(pin.trim())
    }

    fun savePhotoFromUri(uri: Uri, label: String, lockWithPin: Boolean, pin: String? = null): VaultPhotoItem? {
        if (lockWithPin) {
            if (pin.isNullOrBlank() || !verifyPin(pin)) return null
        }

        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val id = "photo_${System.currentTimeMillis()}"
        val cleanLabel = label.trim().ifEmpty { "صورة ${getAllItems().size + 1}" }

        val outFile = if (lockWithPin) {
            val encryptedBytes = transformBytes(rawBytes, pin!!, Cipher.ENCRYPT_MODE)
            File(getVaultFolder(), "$id.locked").apply {
                FileOutputStream(this).use { it.write(encryptedBytes) }
            }
        } else {
            File(getVaultFolder(), "$id.png").apply {
                FileOutputStream(this).use { it.write(rawBytes) }
            }
        }

        val item = VaultPhotoItem(
            id = id,
            label = cleanLabel,
            filePath = outFile.absolutePath,
            isLocked = lockWithPin,
            createdAt = System.currentTimeMillis()
        )
        val updated = getAllItems().toMutableList().apply { add(0, item) }
        saveItemsList(updated)
        return item
    }

    fun lockExistingPhoto(itemId: String, pin: String): Boolean {
        if (!verifyPin(pin)) return false
        val list = getAllItems().toMutableList()
        val idx = list.indexOfFirst { it.id == itemId }
        if (idx == -1) return false
        val item = list[idx]
        if (item.isLocked) return true

        val openFile = File(item.filePath)
        if (!openFile.exists()) return false

        val plainBytes = openFile.readBytes()
        val encryptedBytes = transformBytes(plainBytes, pin, Cipher.ENCRYPT_MODE)
        val lockedFile = File(getVaultFolder(), "${item.id}.locked")
        FileOutputStream(lockedFile).use { it.write(encryptedBytes) }
        openFile.delete()

        list[idx] = item.copy(filePath = lockedFile.absolutePath, isLocked = true)
        saveItemsList(list)
        return true
    }

    fun unlockExistingPhoto(itemId: String, pin: String): File? {
        if (!verifyPin(pin)) return null
        val list = getAllItems().toMutableList()
        val idx = list.indexOfFirst { it.id == itemId }
        if (idx == -1) return null
        val item = list[idx]
        val currentFile = File(item.filePath)
        if (!currentFile.exists()) return null

        if (!item.isLocked) return currentFile

        val encryptedBytes = currentFile.readBytes()
        val plainBytes = transformBytes(encryptedBytes, pin, Cipher.DECRYPT_MODE)
        val openFile = File(getVaultFolder(), "${item.id}.png")
        FileOutputStream(openFile).use { it.write(plainBytes) }
        currentFile.delete()

        list[idx] = item.copy(filePath = openFile.absolutePath, isLocked = false)
        saveItemsList(list)
        return openFile
    }

    fun deletePhoto(itemId: String): Boolean {
        val list = getAllItems().toMutableList()
        val idx = list.indexOfFirst { it.id == itemId }
        if (idx == -1) return false
        val file = File(list[idx].filePath)
        if (file.exists()) file.delete()
        list.removeAt(idx)
        saveItemsList(list)
        return true
    }

    fun getAllItems(): List<VaultPhotoItem> {
        val raw = prefs.getString("vault_items_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<VaultPhotoItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val path = obj.optString("filePath")
                if (id.isNotBlank() && path.isNotBlank()) {
                    result.add(
                        VaultPhotoItem(
                            id = id,
                            label = obj.optString("label", "صورة محفوظة"),
                            filePath = path,
                            isLocked = obj.optBoolean("isLocked", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveItemsList(items: List<VaultPhotoItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("label", item.label)
                    put("filePath", item.filePath)
                    put("isLocked", item.isLocked)
                    put("createdAt", item.createdAt)
                }
            )
        }
        prefs.edit().putString("vault_items_json", arr.toString()).apply()
    }

    private fun transformBytes(data: ByteArray, pin: String, mode: Int): ByteArray {
        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest(pin.trim().toByteArray(Charsets.UTF_8))
        val secretKey = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance("AES")
        cipher.init(mode, secretKey)
        return cipher.doFinal(data)
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
