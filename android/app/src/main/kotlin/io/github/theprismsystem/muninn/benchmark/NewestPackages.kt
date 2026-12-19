package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.family
import java.time.Instant

/**
 * The packages of each source's newest release with one built for this group's GPU, sources in
 * catalog order. A full release wins over a newer prerelease; a source with only prereleases
 * gives its newest.
 */
fun newestPackages(
    catalog: Catalog,
    group: GpuGroup,
): List<PackageRef> =
    catalog.driverSources
        .filter { group.family in it.gpuFamilies }
        .flatMap { source ->
            val usable =
                catalog.releases[source.id]
                    .orEmpty()
                    .filter { release -> release.packages.any { group.family in it.gpuFamilies } }
                    .sortedByDescending { Instant.parse(it.publishedAt) }
            val release = usable.firstOrNull { !it.prerelease } ?: usable.firstOrNull()
            release
                ?.let { chosen ->
                    chosen.packages
                        .filter { group.family in it.gpuFamilies }
                        .map { PackageRef(source.id, chosen.tag, it.name, it.url, it.sizeBytes, it.sha256) }
                }.orEmpty()
        }
