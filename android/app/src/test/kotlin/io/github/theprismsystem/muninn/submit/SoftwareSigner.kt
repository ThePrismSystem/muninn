package io.github.theprismsystem.muninn.submit

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/** A P-256 key in memory, standing in for the keystore's in JVM tests. */
class SoftwareSigner : Signer {
    var keyPair: KeyPair = newKey()
        private set
    var resets = 0
        private set

    private fun newKey(): KeyPair =
        KeyPairGenerator
            .getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair()

    override fun publicKey(): ByteArray = keyPair.public.encoded

    override fun sign(bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private)
            update(bytes)
            sign()
        }

    override fun reset() {
        keyPair = newKey()
        resets += 1
    }
}
