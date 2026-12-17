package io.github.theprismsystem.muninn.device

import android.content.Context
import androidx.core.net.toUri
import io.github.theprismsystem.muninn.DeviceOnly

private const val API = "content://com.aure.clustertune.api"

/** ClusterTune's API, which it serves as a content provider's `call` methods. */
@DeviceOnly
class AndroidClusterTune(
    private val context: Context,
) : ClusterTuneApi {
    override fun call(method: String): ClusterTuneReply? =
        try {
            context.contentResolver.call(API.toUri(), method, null, null)?.let {
                ClusterTuneReply(it.getBoolean("ok"), it.getString("code").orEmpty(), it.getString("data"))
            }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
}
