package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.TypedSubmission
import io.github.theprismsystem.muninn.session.encodeSubmission
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.zip.GZIPOutputStream

/** A request body and its base64 DER signature, for the Muninn-Signature header. */
class SignedBody(
    val bytes: ByteArray,
    val signature: String,
)

@Serializable
private data class Registration(
    val androidId: String,
    val publicKey: String,
    val signedAt: String,
)

private fun timestamp(now: Instant): String = now.truncatedTo(ChronoUnit.SECONDS).toString()

private fun signed(
    bytes: ByteArray,
    signer: Signer,
) = SignedBody(bytes, Base64.getEncoder().encodeToString(signer.sign(bytes)))

/** POST /v1/devices: the Android ID goes to the server here and nowhere else. */
fun signedRegistration(
    androidId: String,
    signer: Signer,
    now: Instant,
): SignedBody {
    val registration = Registration(androidId, Base64.getEncoder().encodeToString(signer.publicKey()), timestamp(now))
    return signed(Json.encodeToString(Registration.serializer(), registration).toByteArray(), signer)
}

/** PUT /v1/sessions/<id>: the draft stamped with the device key and this attempt's time, gzipped, signed. */
fun signedUpload(
    submission: TypedSubmission,
    deviceKey: String,
    signer: Signer,
    now: Instant,
): SignedBody {
    val json = encodeSubmission(submission.copy(deviceKey = deviceKey, signedAt = timestamp(now)))
    val gzipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toByteArray()) } }
    return signed(gzipped.toByteArray(), signer)
}
