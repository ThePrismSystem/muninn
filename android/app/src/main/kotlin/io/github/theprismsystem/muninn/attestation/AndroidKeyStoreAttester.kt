package io.github.theprismsystem.muninn.attestation

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import io.github.theprismsystem.muninn.DeviceOnly
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.ProviderException
import java.security.spec.ECGenParameterSpec

/**
 * Generates an EC P-256 signing key in the Android keystore, with an attestation challenge
 * unless the challenge is null.
 */
@DeviceOnly
class AndroidKeyStoreAttester(
    private val alias: String,
) : KeyAttester {
    override fun attest(
        challenge: ByteArray?,
        includeDeviceProperties: Boolean,
        strongBox: Boolean,
    ): AttestationResult =
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            keyStore.deleteEntry(alias)
            val spec =
                KeyGenParameterSpec
                    .Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setIsStrongBoxBacked(strongBox)
                    .apply {
                        if (challenge != null) {
                            setAttestationChallenge(challenge)
                            setDevicePropertiesAttestationIncluded(includeDeviceProperties)
                        }
                    }.build()
            val keyPair =
                KeyPairGenerator
                    .getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEY_STORE)
                    .apply { initialize(spec) }
                    .generateKeyPair()
            val keyInfo =
                KeyFactory
                    .getInstance(keyPair.private.algorithm, ANDROID_KEY_STORE)
                    .getKeySpec(keyPair.private, KeyInfo::class.java)
            val chain = keyStore.getCertificateChain(alias)?.map { it.encoded }.orEmpty()
            AttestationResult.Success(chain, securityLevelOf(keyInfo.securityLevel))
        } catch (e: GeneralSecurityException) {
            AttestationResult.Failure(describeFailure(e))
        } catch (e: ProviderException) {
            AttestationResult.Failure(describeFailure(e))
        }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
    }
}
