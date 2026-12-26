package io.github.theprismsystem.muninn.session

// Sessions send these names, and pages show only the ones shared/src/runs/settings.ts lists.
// shared/fixtures/ayn-settings.json pins the two lists together.

const val CUSTOM_FAN = "Custom"

/** AYN's `performance_mode` values and the names its menu shows, in the menu's order. */
internal val PERFORMANCE_CODES = mapOf("0" to "Standard", "1" to "Performance", "2" to "High performance")

/** AYN's `fan_mode` values. 2 and 3 belong to an older fan menu the Thor doesn't show. */
internal val FAN_CODES = mapOf("1" to "Quiet", "4" to "Smart", "5" to "Sport", "6" to CUSTOM_FAN)

/** The Thor's performance modes and fan settings as its AYN menu names them. */
val PERFORMANCE_MODES = PERFORMANCE_CODES.values.toList()
val FAN_SETTINGS = FAN_CODES.values.toList()
