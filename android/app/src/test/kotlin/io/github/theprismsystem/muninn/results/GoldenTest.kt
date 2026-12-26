package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.PlayerResult
import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.fail

// site/src/lib/golden.test.ts writes what the site's modules make of the sample to
// shared/fixtures/golden. These tests hold the app's ports to the same output, field by field:
// every field the site gives must be on the app's object, with the same value.

/** The site rounds graph coordinates to tenths of a pixel. */
private const val GRAPH_TOLERANCE = 0.051
private const val TOLERANCE = 1e-9

private fun golden(name: String): JsonObject = Json.parseToJsonElement(fixture("golden/$name.json")).jsonObject

private val JsonElement.text: String get() = jsonPrimitive.content

private fun JsonElement.items(key: String): List<JsonObject> = jsonObject.getValue(key).jsonArray.map { it.jsonObject }

private fun group(id: JsonElement): GpuGroup = GpuGroup.entries.single { it.id == id.text }

private fun resultOf(entry: JsonObject): PlayerResult =
    sample.dataset.results.single {
        it.gpuGroup == group(entry.getValue("group")) &&
            it.console == entry.getValue("console").text &&
            it.player == entry.getValue("player").text
    }

/** An enum as the site spells it: Trend.AHEAD is "ahead", PlayerKind.NATIVE_PORT "native-port". */
private fun spelled(value: Any?): Any? = if (value is Enum<*>) value.name.lowercase().replace('_', '-') else value

private fun fieldOf(
    owner: Any,
    name: String,
    path: String,
): Any? {
    val field =
        owner.javaClass.declaredFields.find { it.name == name }
            ?: fail("$path: ${owner.javaClass.simpleName} has no $name, which the site gives")
    field.isAccessible = true
    return field.get(owner)
}

private fun assertPrimitive(
    expected: JsonPrimitive,
    actual: Any?,
    path: String,
    tolerance: Double,
) {
    when {
        expected.isString -> assertEquals(expected.content, spelled(actual), path)
        expected.booleanOrNull != null -> assertEquals(expected.boolean, actual, path)
        else ->
            assertEquals(
                expected.double,
                (actual as? Number)?.toDouble() ?: fail("$path: $actual"),
                tolerance,
                path,
            )
    }
}

/** Fails unless [actual] has every field of [expected], each equal to the site's value. */
private fun assertMatches(
    expected: JsonElement,
    actual: Any?,
    path: String,
    tolerance: Double = TOLERANCE,
) {
    when (expected) {
        JsonNull -> assertNull(actual, path)
        is JsonPrimitive -> assertPrimitive(expected, actual, path, tolerance)
        is JsonArray -> {
            val list = actual as? List<*> ?: fail("$path: expected a list, got $actual")
            assertEquals(expected.size, list.size, "$path has ${list.size} items, the site ${expected.size}")
            expected.forEachIndexed { index, item -> assertMatches(item, list[index], "$path[$index]", tolerance) }
        }
        is JsonObject -> {
            val owner = assertNotNull(actual, path)
            expected.forEach { (key, value) ->
                assertMatches(value, fieldOf(owner, key, path), "$path.$key", tolerance)
            }
        }
    }
}

class GoldenTest {
    @Test
    fun formatsNumbersLeadsAndCountsAsTheSiteDoes() {
        val format = golden("format")
        format.items("deltas").forEach {
            val percent = it.getValue("percent").jsonPrimitive.double
            val digits = it.getValue("digits").jsonPrimitive.int
            assertMatches(it.getValue("delta"), formatDelta(percent, digits), "delta($percent, $digits)")
        }
        format.items("numbers").forEach {
            val value = it.getValue("value").jsonPrimitive.doubleOrNull
            val digits = it.getValue("digits").jsonPrimitive.int
            assertEquals(it.getValue("text").text, formatNumber(value, digits), "number($value, $digits)")
        }
        format.items("plurals").forEach {
            val count = it.getValue("count").jsonPrimitive.int
            assertEquals(it.getValue("text").text, plural(count, it.getValue("word").text))
        }
        format.items("percents").forEach {
            val fraction = it.getValue("fraction").jsonPrimitive.double
            assertEquals(it.getValue("text").text, percentText(fraction), "percent($fraction)")
        }
        val titles = format.getValue("titles").jsonObject
        assertEquals(
            titles.getValue("sorted").jsonArray.map { it.text },
            titles
                .getValue("titles")
                .jsonArray
                .map { it.text }
                .sortedWith(TITLE_ORDER),
        )
    }

    @Test
    fun namesWhatTheCatalogHoldsAsTheSiteDoes() {
        val names = golden("names")
        val catalog = sample.catalog
        names.items("drivers").forEach {
            val id = it.getValue("id").text
            assertMatches(it.getValue("name"), catalog.driverName(id), "driverName($id)")
        }
        names.items("consoles").forEach {
            assertEquals(it.getValue("name").text, catalog.consoleName(it.getValue("id").text))
        }
        names.items("players").forEach {
            val id = it.getValue("id").text
            assertMatches(it.getValue("name"), catalog.playerOf(id), "playerOf($id)")
        }
        names.items("games").forEach {
            val title = catalog.gameTitle(it.getValue("console").text, it.getValue("id").text)
            assertEquals(it.getValue("title").text, title)
        }
        names.items("groups").forEach {
            val group = group(it.getValue("group"))
            assertEquals(it.getValue("label").text, catalog.groupLabel(group))
            assertEquals(it.getValue("gpu").text, catalog.gpuName(group))
        }
    }

    @Test
    fun comparesEachGamesPlayersAsTheSiteDoes() {
        val compare = golden("compare")
        compare.items("views").forEach {
            val game = it.getValue("game").text
            val view = compareView(sample, group(it.getValue("group")), it.getValue("console").text, game, UTC)
            assertMatches(it.getValue("view"), view, "compareView($game)")
        }
        compare.items("choices").forEach {
            val console = it.getValue("console").text
            val choices = gameChoices(sample, group(it.getValue("group")), console)
            assertMatches(it.getValue("choices"), choices, "gameChoices($console)")
        }
    }

    @Test
    fun ranksEachPlayersDriversAsTheSiteDoes() {
        val views = golden("views")
        views.items("homes").forEach {
            val group = group(it.getValue("group"))
            assertMatches(it.getValue("sections"), homeView(sample, group), "homeView(${group.id})")
        }
        views.items("players").forEach {
            val result = resultOf(it)
            assertMatches(it.getValue("view"), playerView(sample, result, UTC), "playerView(${result.player})")
        }
        views.items("games").forEach {
            val game = it.getValue("game").text
            val view = gameView(sample, resultOf(it), game, UTC)
            assertMatches(it.getValue("view"), view, "gameView(${it.getValue("player").text}, $game)")
        }
    }

    @Test
    fun laysOutEachDeltaGraphAsTheSiteDoes() {
        val graph = golden("graph")
        val size = graph.getValue("size").jsonObject
        val pad = graph.getValue("pad").jsonObject
        val padding =
            GraphPadding(
                top = pad.getValue("top").jsonPrimitive.float,
                right = pad.getValue("right").jsonPrimitive.float,
                bottom = pad.getValue("bottom").jsonPrimitive.float,
                left = pad.getValue("left").jsonPrimitive.float,
            )
        graph.items("graphs").forEachIndexed { index, entry ->
            val points =
                entry.items("points").map {
                    GraphPoint(
                        number = it.getValue("number").jsonPrimitive.int,
                        percent = it.getValue("percent").jsonPrimitive.doubleOrNull,
                        best = it.getValue("best").jsonPrimitive.boolean,
                    )
                }
            val layout =
                deltaGraph(
                    points,
                    size.getValue("width").jsonPrimitive.float,
                    size.getValue("height").jsonPrimitive.float,
                    padding,
                )
            assertMatches(entry.getValue("layout"), layout, "deltaGraph[$index]", GRAPH_TOLERANCE)
        }
    }
}
