package com.anasrizwan.claudex

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/**
 * App lock. The PIN itself is never stored: only a slow salted hash (PBKDF2, 120k rounds). That hash and every setting live in
 * one blob encrypted with an Android Keystore key (AES-GCM, non-exportable), so editing the files changes nothing. Fingerprint
 * unlock uses a separate Keystore key that can only be used right after a fingerprint check. The lock guards the screen; the
 * background monitor and automation keep running while it is locked.
 */
object Lock {
    sealed class Result {
        object Ok : Result()
        class Wrong(val left: Int) : Result()
        class Locked(val seconds: Long) : Result()
    }

    private const val PREF = "claudex_lock"
    private const val BLOB = "blob"
    private const val ALIAS = "claudex_lock_v1"
    private const val BIO_ALIAS = "claudex_bio_v1"
    private const val ITER = 120_000

    private class Data(
        var salt: String = "", var hash: String = "", var enabled: Boolean = false, var bio: Boolean = false,
        var timeout: Int = 30, var scramble: Boolean = true, var secure: Boolean = true,
        var fails: Int = 0, var lockedUntil: Long = 0L
    )

    private lateinit var app: Context
    private var d = Data()
    private var leftAt = 0L
    private var externalUntil = 0L

    var enabled by mutableStateOf(false)
        private set
    var bio by mutableStateOf(false)
        private set
    var timeout by mutableStateOf(30)
        private set
    var scramble by mutableStateOf(true)
        private set
    var secure by mutableStateOf(true)
        private set
    var locked by mutableStateOf(false)
        private set

    fun init(ctx: Context) {
        app = ctx.applicationContext
        load()
        publish()
        locked = d.enabled  // a fresh start is always locked
    }

    private fun publish() {
        enabled = d.enabled; bio = d.bio && d.enabled; timeout = d.timeout; scramble = d.scramble; secure = d.secure
    }

    // ---------- encrypted storage ----------
    private fun vaultKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build()
        )
        return g.generateKey()
    }

    private fun enc(plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, vaultKey())
        val ct = c.doFinal(plain)
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun dec(s: String): ByteArray? = runCatching {
        val p = s.split(":")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, vaultKey(), GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)))
        c.doFinal(Base64.decode(p[1], Base64.NO_WRAP))
    }.getOrNull()

    private fun prefs() = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    private fun save() {
        val o = JSONObject().put("salt", d.salt).put("hash", d.hash).put("enabled", d.enabled).put("bio", d.bio)
            .put("timeout", d.timeout).put("scramble", d.scramble).put("secure", d.secure)
            .put("fails", d.fails).put("lockedUntil", d.lockedUntil)
        prefs().edit().putString(BLOB, enc(o.toString().toByteArray())).commit()
    }

    private fun load() {
        d = Data()
        val s = prefs().getString(BLOB, null) ?: return
        val bytes = dec(s) ?: return
        runCatching {
            val o = JSONObject(String(bytes))
            d = Data(
                o.optString("salt"), o.optString("hash"), o.optBoolean("enabled"), o.optBoolean("bio"),
                o.optInt("timeout", 30), o.optBoolean("scramble", true), o.optBoolean("secure", true),
                o.optInt("fails"), o.optLong("lockedUntil")
            )
        }
    }

    // ---------- PIN ----------
    private fun hashPin(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITER, 256)).encoded

    /** Sets or changes the PIN and turns the lock on. Slow (hashing): call off the main thread. */
    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        d.salt = Base64.encodeToString(salt, Base64.NO_WRAP)
        d.hash = Base64.encodeToString(hashPin(pin, salt), Base64.NO_WRAP)
        d.enabled = true; d.fails = 0; d.lockedUntil = 0L
        save(); publish()
        locked = false
    }

    /** Checks a PIN. Five wrong tries start a waiting time that grows. Slow (hashing): call off the main thread. */
    fun verify(pin: String): Result {
        val now = System.currentTimeMillis()
        if (now < d.lockedUntil) return Result.Locked((d.lockedUntil - now + 999) / 1000)
        val ok = runCatching {
            MessageDigest.isEqual(Base64.decode(d.hash, Base64.NO_WRAP), hashPin(pin, Base64.decode(d.salt, Base64.NO_WRAP)))
        }.getOrDefault(false)
        if (ok) { d.fails = 0; d.lockedUntil = 0L; save(); return Result.Ok }
        d.fails++
        if (d.fails >= 5) {
            val step = minOf(d.fails - 5, 6)
            d.lockedUntil = now + minOf(30_000L shl step, 3_600_000L)
            save()
            return Result.Locked((d.lockedUntil - now + 999) / 1000)
        }
        save()
        return Result.Wrong(5 - d.fails)
    }

    fun waitSeconds(now: Long): Long = maxOf(0L, (d.lockedUntil - now + 999) / 1000)

    fun turnOff() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(BIO_ALIAS) }
        d = Data(); save(); publish(); locked = false
    }

    fun unlock() { locked = false; leftAt = 0L }

    fun changeTimeout(s: Int) { d.timeout = s; save(); publish() }
    fun changeScramble(on: Boolean) { d.scramble = on; save(); publish() }
    fun changeSecure(on: Boolean) { d.secure = on; save(); publish() }
    fun changeBio(on: Boolean) {
        d.bio = on; save(); publish()
        if (!on) runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(BIO_ALIAS) }
    }

    /** The digits of the keypad, shuffled each time when scrambling is on (10 keys: 3 rows of 3, then the last one). */
    fun layout(): List<Char> {
        val base = "1234567890".toList()
        return if (d.scramble) base.shuffled(java.util.Random(SecureRandom().nextLong())) else base
    }

    // ---------- auto-lock ----------
    fun onBackground() { leftAt = System.currentTimeMillis() }

    fun onForeground() {
        if (!d.enabled || locked || leftAt == 0L) return
        val now = System.currentTimeMillis()
        if (now >= externalUntil && now - leftAt >= d.timeout * 1000L) locked = true
        leftAt = 0L
    }

    /** Call just before opening a system screen (file picker, settings, installer): coming back must not re-lock. */
    fun beginExternal() { externalUntil = System.currentTimeMillis() + 120_000L }

    fun applySecure(a: Activity?, on: Boolean) {
        if (a == null) return
        if (on) a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) runCatching { a.setRecentsScreenshotEnabled(!on) }
    }

    // ---------- fingerprint ----------
    fun bioAvailable(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun bioCipher(): Cipher {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(BIO_ALIAS)) {
            val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val b = KeyGenParameterSpec.Builder(BIO_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            g.init(b.build())
            g.generateKey()
        }
        val key = ks.getKey(BIO_ALIAS, null) as SecretKey
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** Asks for a fingerprint. Success only counts when the hardware-backed key really was used. */
    fun promptBio(act: FragmentActivity, onSuccess: () -> Unit, onFail: (String) -> Unit) {
        val cipher = try {
            bioCipher()
        } catch (e: KeyPermanentlyInvalidatedException) {
            changeBio(false)
            onFail("Your fingerprints changed. Unlock with your PIN, then turn fingerprint on again.")
            return
        } catch (e: Exception) {
            onFail("Fingerprint is not available right now.")
            return
        }
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val ok = runCatching { result.cryptoObject?.cipher?.doFinal(ByteArray(1)) }.getOrNull() != null
                if (ok) onSuccess() else onFail("Could not verify the fingerprint.")
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { onFail("") }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ClaudeX")
            .setSubtitle("Use your fingerprint")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
