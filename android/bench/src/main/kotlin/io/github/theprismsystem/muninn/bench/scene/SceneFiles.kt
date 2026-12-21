package io.github.theprismsystem.muninn.bench.scene

/** The commit of KhronosGroup/Vulkan-Samples-Assets the scene comes from. */
const val SCENE_COMMIT = "e138cf0078bb7c66e35ffe8de7dbfccb41cd70dc"

const val SCENE_BASE =
    "https://raw.githubusercontent.com/KhronosGroup/Vulkan-Samples-Assets/" + SCENE_COMMIT + "/scenes/sponza"

const val SCENE_GLTF = "Sponza01.gltf"

data class SceneFile(
    val name: String,
    val sizeBytes: Long,
    val sha256: String,
)

fun sceneUrl(
    base: String,
    name: String,
): String = "$base/$name"

/**
 * Sponza (CC BY 3.0): models from Morgan McGuire's Computer Graphics Archive, converted to glTF
 * with ASTC textures by the Khronos Group. The files at the top of scenes/sponza, as of
 * SCENE_COMMIT.
 */
val SPONZA =
    listOf(
        SceneFile(
            "background.ktx",
            349_676L,
            "a0d1894bcb5b94447c7b5bd941bd674c91a47dd326b3a60894188487ce65e92e",
        ),
        SceneFile(
            "chain_texture.ktx",
            87_564L,
            "7e6244fbff41fb99e04bf132e97c8e6d908489982d3fa14e1bb395cac5cac792",
        ),
        SceneFile(
            "LICENSE.md",
            350L,
            "7faef7881654963d67ba6f9b06c84cf192f43c93a6198656e0aec51c0abd2284",
        ),
        SceneFile(
            "lion.ktx",
            349_676L,
            "c58f0fc9807f15e474328336b8a61dd78133263ae7d1ae7f3c4153eb1ee4bb5b",
        ),
        SceneFile(
            "spnza_bricks_a_diff.ktx",
            349_676L,
            "fb1e9d50a36028a8eaadf1fc3dd42564f706cacff639df7abb8bfe4bffce4504",
        ),
        SceneFile(
            "Sponza01.bin",
            10_714_740L,
            "8abc659ba10b9b43f69d2f857e145c5f5a612ccc700cd163f92c1afa3a3fcd1b",
        ),
        SceneFile(
            "Sponza01.gltf",
            71_028L,
            "2a86fdc2dc92d7c6a740682c61ec97f3101f489a06443c6823aff85bb990e5f6",
        ),
        SceneFile(
            "sponza_arch_diff.ktx",
            349_676L,
            "8cfadfadefba245e48f4e31e0e7800491364244914f73c2477a0c6f040e9b9e4",
        ),
        SceneFile(
            "sponza_ceiling_a_diff.ktx",
            349_676L,
            "cd8947b86e44660b2fc38318e53ef78c5490ec55efb69e45a6d739d085a4b3b2",
        ),
        SceneFile(
            "sponza_column_a_diff.ktx",
            349_676L,
            "723aff8d09cc731f2637f53b8d73855c4ab72ae2be10836eee7b98d05e160b14",
        ),
        SceneFile(
            "sponza_column_b_diff.ktx",
            349_676L,
            "76fe3a88277587e907e0b803ec2cb0f361b1347168fc62ff04f4cb83087b7eee",
        ),
        SceneFile(
            "sponza_column_c_diff.ktx",
            349_676L,
            "cb2b47cfc30bb6d52da7fe98a94e22edd50d4e26dab9c8a524203d6b4c15d833",
        ),
        SceneFile(
            "sponza_curtain_blue_diff.ktx",
            1_398_256L,
            "10876eadb8b9856c22665f72fcdfe842fffa559926197041d872c9b2e96e3b96",
        ),
        SceneFile(
            "sponza_curtain_diff.ktx",
            1_398_256L,
            "90114be88172a7e3c76206b9846746f9fc77f43a025efb56a90c539a3dff5206",
        ),
        SceneFile(
            "sponza_curtain_green_diff.ktx",
            1_398_256L,
            "bebb806a76ca7794c76fb7dbfa5cfe581954ff7ca070d0081f718aa26f3d9cee",
        ),
        SceneFile(
            "sponza_details_diff.ktx",
            349_676L,
            "ea988f1f176282e63a4619b010a79ff9d6e1cb11fcbce29c4e04f1e57318af8d",
        ),
        SceneFile(
            "sponza_fabric_blue_diff.ktx",
            349_676L,
            "95507ba5c9ee16dccb849596a3e58b58f84913910cee2e864bb4edcb6b6c805e",
        ),
        SceneFile(
            "sponza_fabric_diff.ktx",
            349_676L,
            "6c96fb23c4d2a0486c2b8f24e0edf5f23a3db083695c6aa29e96ddd2504c202e",
        ),
        SceneFile(
            "sponza_fabric_green_diff.ktx",
            349_676L,
            "7bfa8c3baeb636e5c6b37889bed0db1bf1f4e993ec4789baa05a24fc50ec7b65",
        ),
        SceneFile(
            "sponza_flagpole_diff.ktx",
            349_676L,
            "8dca4e6c89ef4242fb70596d7673e6d84acd0d6cc659c3c3a9a166c8e38ba1fd",
        ),
        SceneFile(
            "sponza_floor_a_diff.ktx",
            349_676L,
            "ac8edac50b6476930228406772ea97b58b7b34f76f192e97f84ebce0b52b90cd",
        ),
        SceneFile(
            "sponza_roof_diff.ktx",
            349_676L,
            "962f63d66bec3ce8e1bb4c6abdbea2e43679cc168bc265a95285778c47ce1469",
        ),
        SceneFile(
            "sponza_thorn_diff.ktx",
            87_528L,
            "3209f60aef8053d9b3639e850213ff624d1c7585bd5754b4b0140b617927fb0a",
        ),
        SceneFile(
            "vase_dif.ktx",
            349_676L,
            "da73ebf6752be82c1d159d09a7c777bf4966a9fcb9b6d6b1a972aa2bf8d7b3b0",
        ),
        SceneFile(
            "vase_hanging.ktx",
            349_676L,
            "7e7d9c169c9fe1c4b56db2fc1a256d1ac7d96df4eaa9623e6182a1365af9dc8a",
        ),
        SceneFile(
            "vase_plant.ktx",
            349_676L,
            "38db0c445c5ba41ce3b718fe2d549ef77abba8154c25c18cf31ff56d758c8a79",
        ),
        SceneFile(
            "vase_round.ktx",
            349_676L,
            "94b69275631983d10a39f82c8793ff3599091901760de320a3a3818825e935fe",
        ),
    )
