package app.blockway.journal.family

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Locks the family files that travel through the public GitHub repo.
 *
 * A file is AES-256-GCM encrypted with a key made from Reeyansh's username and password
 * (PBKDF2-SHA256, many rounds, random salt). The repo only ever holds the scrambled file, which
 * looks like this: {"v":1,"iter":..,"salt":..,"iv":..,"data":..}. Without the password it can't be read,
 * and GCM refuses any file that was tampered with.
 */
object Vault {
    const val ITERATIONS = 400_000
    private val rng = SecureRandom()
    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()

    class Key(val bytes: ByteArray, val salt: ByteArray, val iterations: Int) {
        fun encode(): String = JSONObject().put("k", b64e.encodeToString(bytes)).put("s", b64e.encodeToString(salt)).put("i", iterations).toString()
        companion object {
            fun decode(s: String): Key = JSONObject(s).let { Key(b64d.decode(it.getString("k")), b64d.decode(it.getString("s")), it.getInt("i")) }
        }
    }

    class WrongPassword : Exception("Username or password isn't right.")

    /** Usernames are not case-sensitive; passwords are. */
    fun derive(username: String, password: String, salt: ByteArray = newSalt(), iterations: Int = ITERATIONS): Key {
        val spec = PBEKeySpec((username.trim().lowercase() + "\n" + password).toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Key(bytes, salt, iterations)
    }

    fun newSalt(): ByteArray = ByteArray(16).also { rng.nextBytes(it) }

    fun seal(key: Key, plain: String): String {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.bytes, "AES"), GCMParameterSpec(128, iv))
        return JSONObject().put("v", 1).put("iter", key.iterations).put("salt", b64e.encodeToString(key.salt))
            .put("iv", b64e.encodeToString(iv)).put("data", b64e.encodeToString(c.doFinal(plain.toByteArray()))).toString()
    }

    /** The salt and rounds a sealed file was made with, so the same key can be re-made from the password. */
    fun params(sealed: String): Pair<ByteArray, Int> = JSONObject(sealed).let { b64d.decode(it.getString("salt")) to it.getInt("iter") }

    /** True when this key is the one the file was sealed with (same salt and rounds). */
    fun matches(key: Key, sealed: String): Boolean = params(sealed).let { (s, i) -> s.contentEquals(key.salt) && i == key.iterations }

    fun open(key: Key, sealed: String): String {
        val o = JSONObject(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.bytes, "AES"), GCMParameterSpec(128, b64d.decode(o.getString("iv"))))
        return try { String(c.doFinal(b64d.decode(o.getString("data")))) } catch (e: javax.crypto.AEADBadTagException) { throw WrongPassword() }
    }

    /** Opens a file with a username and password: re-makes the key from the file's salt. Returns the key too, to keep. */
    fun openWith(username: String, password: String, sealed: String): Pair<Key, String> {
        val (salt, iter) = params(sealed)
        val key = derive(username, password, salt, iter)
        return key to open(key, sealed)
    }
}
