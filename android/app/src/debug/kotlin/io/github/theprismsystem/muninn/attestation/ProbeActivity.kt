package io.github.theprismsystem.muninn.attestation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.muninn.DeviceOnly
import java.io.File
import java.security.SecureRandom

/** Debug builds only. Runs the attestation probe and writes files/attestation-probe.txt. */
@DeviceOnly
class ProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val challenge = ByteArray(CHALLENGE_BYTES).also { SecureRandom().nextBytes(it) }
        val text = AttestationProbe(AndroidKeyStoreAttester(PROBE_ALIAS)).run(challenge).toText()
        File(filesDir, "attestation-probe.txt").writeText(text)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = text,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                    )
                }
            }
        }
    }

    private companion object {
        const val CHALLENGE_BYTES = 32
        const val PROBE_ALIAS = "muninn-attestation-probe"
    }
}
