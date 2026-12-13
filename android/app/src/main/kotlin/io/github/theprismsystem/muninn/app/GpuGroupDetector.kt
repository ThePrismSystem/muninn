package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup

/**
 * The Thor's chips by SoC model, as Build.SOC_MODEL reports them. A Thor reports the
 * embedded part's name, such as QCS8550 for the Snapdragon 8 Gen 2.
 */
private val CHIPS =
    mapOf(
        "SM8550" to GpuGroup.ADRENO_740,
        "QCS8550" to GpuGroup.ADRENO_740,
        "SM8250" to GpuGroup.ADRENO_650,
        "QCS8250" to GpuGroup.ADRENO_650,
    )

/** The GPU group for this chip, or null on a device that isn't a Thor. */
fun detectGroup(socModel: String): GpuGroup? = CHIPS.entries.find { (chip, _) -> socModel.startsWith(chip) }?.value
