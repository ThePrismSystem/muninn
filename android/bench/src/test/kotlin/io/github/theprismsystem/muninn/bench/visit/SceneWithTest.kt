package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.scene.SCENE_GLTF
import io.github.theprismsystem.muninn.bench.scene.writeTwoMeshScene
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SceneWithTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun writeScene(edit: (String) -> String = { it }) {
        val dir = folder.root.resolve("scene").apply { mkdirs() }
        writeTwoMeshScene(dir, edit).renameTo(dir.resolve(SCENE_GLTF))
    }

    @Test
    fun aSceneThatReadsIsReady() {
        writeScene()
        assertEquals(2, assertIs<Gathered.Ready>(sceneWith(folder.root, null)).scene.meshes.size)
    }

    @Test
    fun aMissingSceneDidntRead() {
        val problem = assertIs<Gathered.Problem>(sceneWith(folder.root, null))
        assertTrue(problem.reason.startsWith("the scene didn't read: "), problem.reason)
    }

    @Test
    fun aBrokenSceneSaysWhy() {
        writeScene { it.replace("\"indices\": 3, ", "") }
        assertEquals("mesh 0 has no indices", assertIs<Gathered.Problem>(sceneWith(folder.root, null)).reason)
    }
}
