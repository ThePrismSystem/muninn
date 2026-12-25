package io.github.theprismsystem.muninn.device

/** ClusterTune, the CPU and GPU tuning app Muninn reads clock caps from. */
const val CLUSTERTUNE_PACKAGE = "com.aure.clustertune"

/** One reply from ClusterTune's API: its `code`, and the method's JSON `data` when [ok]. */
data class ClusterTuneReply(
    val ok: Boolean,
    val code: String,
    val data: String?,
)

/** ClusterTune's API. A call without access opens ClusterTune's prompt, over whatever is on screen. */
fun interface ClusterTuneApi {
    /** The reply, or null when ClusterTune has no API to call. */
    fun call(method: String): ClusterTuneReply?
}

enum class ClusterTuneAccess { NOT_INSTALLED, NOT_ASKED, PENDING, DENIED, ALLOWED }

/** Which install of ClusterTune let Muninn read it, kept between launches. */
interface ClusterTuneGrant {
    /** ClusterTune's first install time when it let Muninn in; null until it has. A reinstalled
     *  copy asks again, so Muninn waits for the owner's press before calling it. */
    var clusterTuneInstall: Long?
}
