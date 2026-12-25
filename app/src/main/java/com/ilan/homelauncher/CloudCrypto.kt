package com.ilan.homelauncher

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption for the cloud backup snapshot (stage 3b).
 *
 * The snapshot is encrypted on the phone before it is sent to Supabase, with a
 * key derived from the user's backup code. The server only ever sees the
 * envelope below, never the layout/notes in plain text.
 *
 * Envelope (stored as the p_data JSON object):
 *   {"v":2,"alg":"PBKDF2WithHmacSHA256+AES-256-GCM","iter":210000,
 *    "salt":"<base64 16 bytes>","iv":"<base64 12 bytes>","data":"<base64>"}
 *
 * A fresh random salt and IV are used for every backup. The code itself is a
 * 16-character random code (~80 bits), so the iteration count is defence in
 * depth rather than the only barrier; 210k keeps derivation well under a
 * second on a phone. The iteration count travels in the envelope so it can be
 * raised later without breaking older backups.
 *
 * This file has no Android imports on purpose, so the logic can be unit
 * tested on a plain JVM.
 */
object CloudCrypto {
    const val VERSION = 2
    private const val ITERATIONS = 210_000
    private const val ALG = "PBKDF2WithHmacSHA256+AES-256-GCM"

    /**
     * Canonical form of the backup code for key derivation: letters/digits
     * only, upper-case. Hyphens, spaces and bidi marks from typing/pasting
     * must not change the key — in v46 they did, so a code typed without
     * hyphens could not decrypt a backup made with the stored hyphenated code.
     */
    fun canonicalCode(code: String): String = code.uppercase().filter { it.isLetterOrDigit() }

    /** The stored/displayed form: groups of four separated by hyphens. */
    fun hyphenatedCode(code: String): String = canonicalCode(code).chunked(4).joinToString("-")

    private fun deriveKey(codeForm: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(codeForm.toCharArray(), salt, iterations, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    /** Encrypts [plain] (the snapshot JSON) and returns the envelope as a JSON string. */
    fun encrypt(code: String, plain: String): String {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(canonicalCode(code), salt, ITERATIONS), GCMParameterSpec(128, iv))
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return "{\"v\":$VERSION,\"alg\":\"$ALG\",\"iter\":$ITERATIONS," +
            "\"salt\":\"${b64.encodeToString(salt)}\",\"iv\":\"${b64.encodeToString(iv)}\"," +
            "\"data\":\"${b64.encodeToString(data)}\"}"
    }

    /** True if [json] (the stored p_data object as text) is an encrypted envelope. */
    fun isEnvelope(json: String): Boolean =
        Regex("\"v\"\\s*:\\s*$VERSION\\b").containsMatchIn(json) &&
            json.contains("\"salt\"") && json.contains("\"iv\"") && json.contains("\"data\"")

    /**
     * Decrypts an envelope. Throws on a wrong code or damaged data
     * (AEADBadTagException / IllegalArgumentException) — callers must catch
     * and leave the current layout untouched.
     */
    fun decrypt(code: String, envelopeJson: String): String {
        fun field(name: String): String {
            val raw = Regex("\"$name\"\\s*:\\s*\"([^\"]+)\"").find(envelopeJson)?.groupValues?.get(1)
                ?: throw IllegalArgumentException("missing $name")
            // The envelope reaches here via JSONObject.toString() on Android,
            // which escapes '/' as '\/' inside strings. v46 fed that escaped
            // text straight to the Base64 decoder, which rejected the
            // backslash ("Illegal base64 character 5c") — every real backup
            // contains '/' in its Base64, so restore always failed. Undo JSON
            // string escapes before decoding.
            return raw.replace("\\/", "/").replace("\\\"", "\"").replace("\\\\", "\\")
        }
        val iter = Regex("\"iter\"\\s*:\\s*(\\d+)").find(envelopeJson)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalArgumentException("missing iter")
        require(iter in 50_000..2_000_000) { "unreasonable iter" }
        val b64 = Base64.getDecoder()
        val salt = b64.decode(field("salt"))
        val iv = b64.decode(field("iv"))
        val data = b64.decode(field("data"))
        require(salt.size in 8..64 && iv.size in 8..32) { "bad salt/iv size" }
        // Try the canonical form first (current), then the forms v46 could
        // have derived from: the stored hyphenated code and the code exactly
        // as typed. A backup already uploaded by v46 stays restorable.
        val forms = listOf(canonicalCode(code), hyphenatedCode(code), code.trim().uppercase()).distinct()
        var lastError: Exception? = null
        for (form in forms) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKey(form, salt, iter), GCMParameterSpec(128, iv))
                return cipher.doFinal(data).toString(Charsets.UTF_8)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("decrypt failed")
    }
}
