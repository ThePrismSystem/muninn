package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The shared fixture's signatures, which the API's tests verify with its own code, came from the
 * JDK's SHA256withECDSA over P-256, the algorithm and DER encoding KeystoreSigner uses.
 */
class JdkSignaturesTest {
    private val vectors = Json.parseToJsonElement(fixture("jdk-signatures.json")).jsonObject

    private fun field(name: String) = Base64.getDecoder().decode(vectors.getValue(name).jsonPrimitive.content)

    @Test
    fun verifiesAsTheAppSigns() {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(field("publicKey")))
        val body =
            vectors
                .getValue("body")
                .jsonPrimitive.content
                .toByteArray()
        val signatures = vectors.getValue("signatures").jsonArray.map { it.jsonObject }
        assertEquals(listOf("32-32", "33-33", "33-32", "32-33", "short"), signatures.map { it.string("shape") })
        signatures.forEach { case ->
            val verifier = Signature.getInstance("SHA256withECDSA").apply { initVerify(key) }
            verifier.update(body)
            assertTrue(verifier.verify(Base64.getDecoder().decode(case.string("signature"))), case.string("shape"))
        }
    }
}

private fun kotlinx.serialization.json.JsonObject.string(name: String) = getValue(name).jsonPrimitive.content
