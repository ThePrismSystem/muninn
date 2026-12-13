package io.github.theprismsystem.muninn.device

/** The build the debug report describes, from BuildConfig. */
data class BuildReport(
    val packageName: String,
    val version: String,
    val buildType: String,
    val apiUrl: String,
    val dataUrl: String,
)

/** What the device says about itself, read for the debug report. It holds no device ID. */
data class DeviceReport(
    val manufacturer: String,
    val model: String,
    val device: String,
    val hardware: String,
    val board: String,
    val socManufacturer: String,
    val socModel: String,
    /** The chip set through `debug.muninn.soc`, which debug builds read in place of [socModel]. */
    val socOverride: String?,
    val android: String,
    val sdk: Int,
    val build: String,
    val memBytes: Long,
    val glRenderer: String,
    val glVersion: String,
    val batteryPercent: Int,
    val batteryTempC: Double,
    val displays: List<DisplayReport>,
    val ownDisplay: Int,
    val bottomDisplay: Int?,
    /** Every app with a launcher entry, which is all the app can see installed. */
    val apps: List<AppReport>,
)

data class DisplayReport(
    val id: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val dpi: Int,
    val presentation: Boolean,
)

data class AppReport(
    val label: String,
    val packageName: String,
    val version: String,
)
