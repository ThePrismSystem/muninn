package io.github.theprismsystem.muninn.profile

// Peanuts Native's per-game rows that change how it draws on the Thor, read from each game's
// dm/games/<title id>/game.tsv at f96bf82. Rows for crashes and wrong drawing are prose there,
// and rows for other phones' GPUs are left out.

enum class GameEffect {
    /** The launcher's Background pipelines switch off: draws wait for their pipelines. */
    BACKGROUND_PIPELINES_OFF,

    /** push_desc_qcom_old off: sets per draw on Qualcomm's old driver. */
    PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM,

    /** DM_VK_NO_OCCLUSION. */
    NO_OCCLUSION,

    /** IR3_SHADER_DEBUG=nopreamble. */
    NO_PREAMBLE,

    /** fps_cap=30. */
    CAP_30,

    /** PRESENT_TL_NO_PREWAIT. */
    PRESENT_NO_HOST_WAIT,

    /** Peanuts recommends Turnip; the owner picks drivers, so this is only a note. */
    SUGGESTS_TURNIP,
}

/** The drivers a row is for; a null field matches anything. */
data class DriverMatch(
    val driverId: Int? = null,
    val gpu: Int? = null,
    val gpuMask: Int = -1,
    val version: Long? = null,
    val qcomOld: Boolean? = null,
) {
    fun matches(d: PeanutsDriver): Boolean =
        (
            driverId == null ||
                driverId ==
                if (d.qualcomm) {
                    QUALCOMM
                } else if (d.turnip) {
                    TURNIP
                } else {
                    -1
                }
        ) &&
            (gpu == null || d.gpu and gpuMask == gpu) &&
            (version == null || d.version == version) &&
            (qcomOld == null || d.qcomOld == qcomOld)
}

data class GameRow(
    val catalogId: String,
    val titleId: String,
    val match: DriverMatch,
    val effects: Set<GameEffect>,
    val note: String? = null,
)

private const val ADRENO_650 = 0x06050000
private const val GPU_FAMILY = 0xffffff00.toInt()
private const val TRAILS_TURNIP = 0x06802063L
private const val THOR_STOCK = 0x802a4035L

private const val SUGGESTS = "Peanuts suggests Turnip for this game whenever Qualcomm's driver is in use"
private const val SUGGESTS_BEFORE_800 =
    "Peanuts suggests Turnip for this game whenever Qualcomm's driver before 512.800 is in use"
private const val SUGGESTS_THOR_STOCK =
    "Peanuts suggests Turnip for this game with Qualcomm's driver 512.676.53 on the Adreno 740"

private val anyDriver = DriverMatch()
private val onQualcomm = DriverMatch(driverId = QUALCOMM)

private fun backgroundOff(
    catalogId: String,
    titleId: String,
) = GameRow(catalogId, titleId, anyDriver, setOf(GameEffect.BACKGROUND_PIPELINES_OFF))

private fun pushOff(
    catalogId: String,
    titleId: String,
) = GameRow(catalogId, titleId, DriverMatch(qcomOld = true), setOf(GameEffect.PUSH_DESCRIPTORS_OFF_ON_OLD_QUALCOMM))

private fun suggests(
    catalogId: String,
    titleId: String,
    match: DriverMatch = onQualcomm,
    note: String = SUGGESTS,
) = GameRow(catalogId, titleId, match, setOf(GameEffect.SUGGESTS_TURNIP), note)

val PEANUTS_GAMES: List<GameRow> =
    listOf(
        GameRow("doom-eternal", "0100B1A00D8CE000", DriverMatch(gpu = ADRENO_740), setOf(GameEffect.CAP_30)),
        GameRow(
            "doom-eternal",
            "0100B1A00D8CE000",
            DriverMatch(driverId = TURNIP, gpu = ADRENO_740),
            setOf(GameEffect.NO_OCCLUSION, GameEffect.NO_PREAMBLE),
        ),
        backgroundOff("master-detective-archives-rain-code", "0100149019460000"),
        backgroundOff("outer-wilds", "01003DC0144B6000"),
        backgroundOff("no-more-heroes-3", "01007C600EB42000"),
        backgroundOff("europa", "0100C8E01DD16000"),
        backgroundOff("triangle-strategy", "0100CC80140F8000"),
        pushOff("tales-of-eternia-remastered", "010006E0230AC000"),
        pushOff("red-dead-redemption", "01007820196A6000"),
        GameRow(
            "trails-in-the-sky-2nd-chapter",
            "01007A2027548000",
            DriverMatch(driverId = TURNIP, gpu = ADRENO_650, gpuMask = GPU_FAMILY, version = TRAILS_TURNIP),
            setOf(GameEffect.PRESENT_NO_HOST_WAIT),
        ),
        suggests("metroid-prime-remastered", "010012101468C000"),
        suggests("mario-and-luigi-brothership", "01006D0017F7A000"),
        suggests("the-house-of-the-dead-2-remake", "01007A3024D10000"),
        suggests("devil-may-cry-3-special-edition", "01007B600D5BC000"),
        suggests("ball-x-pit", "010086A022444000"),
        suggests("the-house-of-the-dead-remake", "010088401495E000"),
        suggests("dispatch", "01008BA02525A000"),
        suggests(
            "sea-of-stars",
            "01008C0016544000",
            DriverMatch(driverId = QUALCOMM, qcomOld = true),
            SUGGESTS_BEFORE_800,
        ),
        suggests("good-job", "0100B0500FE4E000"),
        suggests("k-pop-rising-dream-to-shine", "0100C9302832C000"),
        suggests("nba-2k26", "0100CBF022E18000"),
        suggests("triangle-strategy", "0100CC80140F8000"),
        suggests("crash-bandicoot-n-sane-trilogy", "0100D1B006744000"),
        suggests(
            "pokemon-legends-z-a",
            "0100F43008C44000",
            DriverMatch(driverId = QUALCOMM, gpu = ADRENO_740, version = THOR_STOCK),
            SUGGESTS_THOR_STOCK,
        ),
    )

/** The effects of every row for [game] whose driver match holds for [driver]. */
fun gameEffects(
    game: String?,
    driver: PeanutsDriver,
): Set<GameEffect> =
    PEANUTS_GAMES.filter { it.catalogId == game && it.match.matches(driver) }.flatMap { it.effects }.toSet()
