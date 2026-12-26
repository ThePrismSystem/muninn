package io.github.theprismsystem.muninn.app

import android.content.Context
import androidx.core.content.edit
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.data.GpuGroup

private const val FILE = "muninn"
private const val GROUP = "group"
private const val CONSOLE = "lastConsole"
private const val PLAYER = "lastPlayer"
private const val SAMPLE = "useSample"
private const val CLUSTERTUNE = "clusterTuneInstall"

/** The settings in the app's private shared preferences. */
@DeviceOnly
class SharedPrefsSettings(
    context: Context,
) : Settings {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var group: GpuGroup?
        get() = prefs.getString(GROUP, null)?.let { id -> GpuGroup.entries.find { it.id == id } }
        set(value) = prefs.edit { putString(GROUP, value?.id) }

    override var lastViewed: Pair<String, String>?
        get() {
            val console = prefs.getString(CONSOLE, null)
            val player = prefs.getString(PLAYER, null)
            return if (console != null && player != null) console to player else null
        }
        set(value) =
            prefs.edit {
                putString(CONSOLE, value?.first)
                putString(PLAYER, value?.second)
            }

    override var useSample: Boolean?
        get() = if (prefs.contains(SAMPLE)) prefs.getBoolean(SAMPLE, true) else null
        set(value) = prefs.edit { if (value == null) remove(SAMPLE) else putBoolean(SAMPLE, value) }

    override var clusterTuneInstall: Long?
        get() = if (prefs.contains(CLUSTERTUNE)) prefs.getLong(CLUSTERTUNE, 0L) else null
        set(value) = prefs.edit { if (value == null) remove(CLUSTERTUNE) else putLong(CLUSTERTUNE, value) }

    override fun barPlace(player: String): BarPlace? = barPlaceOf(prefs.getString(barPlaceKey(player), null))

    override fun setBarPlace(
        player: String,
        place: BarPlace,
    ) = prefs.edit { putString(barPlaceKey(player), place.encoded()) }
}
