package io.github.theprismsystem.muninn.bench.scene

import java.nio.ByteBuffer

/** Why the scene's files can't be drawn, in words the owner sees. */
class SceneError(
    message: String,
) : Exception(message)

/** One primitive of the scene, drawn with its node's transform (column-major 4x4). */
class SceneMesh(
    val firstIndex: Int,
    val indexCount: Int,
    val vertexOffset: Int,
    val material: Int,
    val transform: FloatArray,
)

/**
 * Every vertex and index of the scene, in direct little-endian buffers for the renderer.
 * Vertices are 32 bytes: position xyz, normal xyz and uv as floats. Indices are uint32, local
 * to their mesh.
 */
class SceneGeometry(
    val vertices: ByteBuffer,
    val vertexCount: Int,
    val indices: ByteBuffer,
    val indexCount: Int,
)

/** The scene's extent in world space, after each mesh's transform. */
class Bounds(
    val min: FloatArray,
    val max: FloatArray,
)

class SceneData(
    val geometry: SceneGeometry,
    val meshes: List<SceneMesh>,
    /** For each material, its base colour texture's index in [textures]. */
    val materialTextures: List<Int>,
    val textures: List<KtxTexture>,
    /** The way the scene's directional light shines. */
    val lightDirection: FloatArray,
    val bounds: Bounds,
)
