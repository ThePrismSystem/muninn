package io.github.theprismsystem.muninn.submit

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.theprismsystem.muninn.DeviceOnly
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/** Signs request bodies with this device's P-256 key. */
interface Signer {
    /** The public key as SubjectPublicKeyInfo bytes. */
    fun publicKey(): ByteArray

    /** A DER SHA256withECDSA signature over [bytes]. */
    fun sign(bytes: ByteArray): ByteArray

    /** Replaces the key with a new one, for registering again. */
    fun reset()
}

/** A key in the Android keystore, made on first use; the private half never leaves it. */
@DeviceOnly
class KeystoreSigner(
    private val alias: String = "muninn-device",
) : Signer {
    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private fun generate() {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        KeyPairGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEY_STORE)
            .apply { initialize(spec) }
            .generateKeyPair()
    }

    private fun entry(): KeyStore.PrivateKeyEntry {
        val store = keyStore()
        if (!store.containsAlias(alias)) generate()
        return keyStore().getEntry(alias, null) as? KeyStore.PrivateKeyEntry
            ?: throw KeyStoreException("$alias isn't a private key")
    }

    override fun publicKey(): ByteArray = entry().certificate.publicKey.encoded

    override fun sign(bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(entry().privateKey)
            update(bytes)
            sign()
        }

    override fun reset() {
        keyStore().deleteEntry(alias)
        generate()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
    }
}
