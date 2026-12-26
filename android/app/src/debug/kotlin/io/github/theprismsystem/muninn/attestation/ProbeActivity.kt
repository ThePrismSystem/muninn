package io.github.theprismsystem.muninn.attestation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.theprismsystem.muninn.DeviceOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom

/**
 * Debug builds only. Runs the attestation probe off the main thread, since StrongBox can take
 * seconds to make a key, writes files/attestation-probe.txt and shows the report with buttons
 * to copy or share it.
 */
@DeviceOnly
class ProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var report by mutableStateOf<String?>(null)
        lifecycleScope.launch { report = withContext(Dispatchers.Default) { probe() } }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        val text = report
                        if (text == null) {
                            Text("Making the probe's keys. StrongBox can take a few seconds.")
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { copy(text) }) { Text("Copy report") }
                                OutlinedButton(onClick = { share(text) }) { Text("Share") }
                            }
                            Text(
                                text = text,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun probe(): String {
        val challenge = ByteArray(CHALLENGE_BYTES).also { SecureRandom().nextBytes(it) }
        val report = AttestationProbe(AndroidKeyStoreAttester(PROBE_ALIAS)).run(challenge).toText()
        val text = deviceLines().joinToString("\n", postfix = "\n\n") + report
        File(filesDir, "attestation-probe.txt").writeText(text)
        return text
    }

    private fun deviceLines(): List<String> {
        fun feature(name: String) = if (packageManager.hasSystemFeature(name)) "yes" else "no"
        return listOf(
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}",
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), patch ${Build.VERSION.SECURITY_PATCH}",
            "Hardware keystore feature: ${feature(PackageManager.FEATURE_HARDWARE_KEYSTORE)}",
            "StrongBox feature: ${feature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)}",
            "App attest key feature: ${feature(PackageManager.FEATURE_KEYSTORE_APP_ATTEST_KEY)}",
            // The constant for this feature is public from API 37; the feature itself is older.
            "Device ID attestation feature: ${feature("android.software.device_id_attestation")}",
        )
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Muninn attestation probe", text))
    }

    private fun share(text: String) {
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    private companion object {
        const val CHALLENGE_BYTES = 32
        const val PROBE_ALIAS = "muninn-attestation-probe"
    }
}
