package io.github.lebapppsy.habitcheck

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Account(val repo: String, val token: String) {
    override fun toString() = "Account($repo)" // Keeps the token out of logs.
}

/** Remembers the GitHub connection. */
interface Vault {
    fun read(): Account?
    fun write(account: Account?)
}

/**
 * Encrypts the token with a key that never
 * leaves the phone's own key store, and it is left out of Android's backups.
 */
class PhoneVault(context: Context) : Vault {
    private val saved = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    override fun read(): Account? = try {
        val bytes = Base64.decode(saved.getString("token", null)!!, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        Account(saved.getString("repo", null)!!, cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
    } catch (_: Exception) {
        null // Nothing saved, or the phone's key is gone: connect again.
    }

    override fun write(account: Account?) {
        if (account == null) {
            saved.edit().clear().commit()
            return
        }
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(account.token.toByteArray())
        check(saved.edit().putString("repo", account.repo).putString("token", Base64.encodeToString(bytes, Base64.NO_WRAP)).commit())
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "github"
        const val CIPHER = "AES/GCM/NoPadding"
    }
}
