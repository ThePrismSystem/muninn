package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup

/** The Thor's chips by SoC model, as Build.SOC_MODEL reports them. */
private val CHIPS =
    mapOf(
        "SM8550" to GpuGroup.ADRENO_740,
        "SM8250" to GpuGroup.ADRENO_650,
    )

/** The GPU group for this chip, or null on a device that isn't a Thor. */
fun detectGroup(socModel: String): GpuGroup? = CHIPS.entries.find { (chip, _) -> socModel.startsWith(chip) }?.value
