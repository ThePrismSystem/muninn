package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.DriverPackage
import io.github.theprismsystem.muninn.data.DriverSource
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.Release
import org.junit.Test
import kotlin.test.assertEquals

class NewestPackagesTest {
    private val sevenOnly = listOf("adreno-7xx")

    private fun source(
        id: String,
        families: List<String> = listOf("adreno-6xx", "adreno-7xx"),
    ) = DriverSource(id, id, "owner/$id", families)

    private fun pkg(
        name: String,
        families: List<String> = sevenOnly,
    ) = DriverPackage(name, "https://github.com/example/$name", 1_000, "ab".repeat(32), families)

    private fun release(
        tag: String,
        day: Int,
        packages: List<DriverPackage>,
        prerelease: Boolean = false,
    ) = Release(tag, tag, "2026-11-%02dT00:00:00Z".format(day), prerelease, "https://github.com/example/$tag", packages)

    private fun catalog(
        sources: List<DriverSource>,
        releases: Map<String, List<Release>>,
    ) = Catalog("2026-12-19T00:00:00Z", emptyList(), emptyList(), sources, emptyList(), emptyList(), releases)

    private fun names(found: List<PackageRef>) = found.map { "${it.source} ${it.release} ${it.name}" }

    @Test
    fun takesTheNewestReleaseOfEachSourceForTheFamily() {
        val found =
            newestPackages(
                catalog(
                    listOf(source("b"), source("a")),
                    mapOf(
                        "a" to listOf(release("a1", 1, listOf(pkg("a1.zip"))), release("a2", 2, listOf(pkg("a2.zip")))),
                        "b" to listOf(release("b2", 4, listOf(pkg("b2.zip")))),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(listOf("b b2 b2.zip", "a a2 a2.zip"), names(found))
    }

    @Test
    fun leavesOutSourcesNotBuiltForTheGroup() {
        val eightOnly = listOf("adreno-8xx")
        val found =
            newestPackages(
                catalog(
                    listOf(source("e", eightOnly)),
                    mapOf(
                        "e" to listOf(release("e1", 1, listOf(pkg("e.zip", eightOnly)))),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(emptyList(), found)
    }

    @Test
    fun prefersAFullReleaseOverANewerPrerelease() {
        val found =
            newestPackages(
                catalog(
                    listOf(source("a")),
                    mapOf(
                        "a" to
                            listOf(
                                release("beta", 9, listOf(pkg("beta.zip")), prerelease = true),
                                release("full", 3, listOf(pkg("full.zip"))),
                            ),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(listOf("a full full.zip"), names(found))
    }

    @Test
    fun takesAPrereleaseWhenThatIsAllThereIs() {
        val found =
            newestPackages(
                catalog(
                    listOf(source("a")),
                    mapOf(
                        "a" to
                            listOf(
                                release("beta1", 2, listOf(pkg("beta1.zip")), prerelease = true),
                                release("beta2", 5, listOf(pkg("beta2.zip")), prerelease = true),
                            ),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(listOf("a beta2 beta2.zip"), names(found))
    }

    @Test
    fun skipsAReleaseWithNoPackageForTheFamily() {
        val found =
            newestPackages(
                catalog(
                    listOf(source("a")),
                    mapOf(
                        "a" to
                            listOf(
                                release("new", 9, listOf(pkg("a8xx.zip", listOf("adreno-8xx")))),
                                release("magisk", 8, emptyList()),
                                release("old", 1, listOf(pkg("old.zip"))),
                            ),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(listOf("a old old.zip"), names(found))
    }

    @Test
    fun leavesOutPackagesForOtherFamilies() {
        val found =
            newestPackages(
                catalog(
                    listOf(source("a")),
                    mapOf(
                        "a" to listOf(release("r", 1, listOf(pkg("six.zip", listOf("adreno-6xx")), pkg("seven.zip")))),
                    ),
                ),
                GpuGroup.ADRENO_740,
            )
        assertEquals(listOf("a r seven.zip"), names(found))
        val lite =
            newestPackages(
                catalog(
                    listOf(source("a")),
                    mapOf(
                        "a" to listOf(release("r", 1, listOf(pkg("six.zip", listOf("adreno-6xx")), pkg("seven.zip")))),
                    ),
                ),
                GpuGroup.ADRENO_650,
            )
        assertEquals(listOf("a r six.zip"), names(lite))
    }

    @Test
    fun carriesUrlSizeAndDigest() {
        val found =
            newestPackages(
                catalog(listOf(source("a")), mapOf("a" to listOf(release("r", 1, listOf(pkg("p.zip")))))),
                GpuGroup.ADRENO_740,
            )
        assertEquals(
            listOf(PackageRef("a", "r", "p.zip", "https://github.com/example/p.zip", 1_000, "ab".repeat(32))),
            found,
        )
    }
}
