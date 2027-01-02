package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.SignStroke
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
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.abs

/** The alphabet of thread, read from the app's own asset. */
fun clothLines() = ClothLines { File("src/main/assets/cloth/letters.json").inputStream() }

/** What `packages/cloth` answers: its golden files and the drawings they are made of. */
object GoldenCloth {
    /** Lengths. The ring has its own. */
    const val TOLERANCE = 1e-4
    const val RING_TOLERANCE = 0.01

    private fun read(name: String): JsonElement =
        Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/$name")) { "no $name in the test resources" }
                .use { it.readBytes().decodeToString() },
        )

    private val plansFile by lazy { read("plans.json").jsonObject }
    private val inputs by lazy { read("inputs.json").jsonObject }

    val pieces: Map<String, ClothPiece> by lazy { plansFile.getValue("pieces").jsonObject.mapValues { piece(it.value.jsonObject) } }
    val plans: List<JsonObject> by lazy { plansFile.getValue("plans").jsonArray.map { it.jsonObject } }
    val threads: List<JsonObject> by lazy { plansFile.getValue("threads").jsonArray.map { it.jsonObject } }
    val outlines: List<JsonArray> by lazy { plansFile.getValue("outlines").jsonArray.map { it.jsonArray } }

    val ringMonths: List<JsonObject> by lazy { read("ring.json").jsonArray.map { it.jsonObject } }
    val rows: List<JsonObject> by lazy { read("row.json").jsonArray.map { it.jsonObject } }

    /** The drawings of `inputs.json`, by name, under `people` or `hard`. */
    fun drawings(group: String): Map<String, List<SignStroke>?> = inputs.getValue(group).jsonObject.mapValues { strokes(it.value) }

    fun strokes(json: JsonElement): List<SignStroke>? =
        if (json is JsonNull) {
            null
        } else {
            json.jsonArray.map {
                val stroke = it.jsonObject
                SignStroke(stroke.getValue("d").jsonPrimitive.content, stroke.getValue("width").jsonPrimitive.double)
            }
        }

    fun pebbles(json: JsonElement): List<RingPebble> =
        json.jsonArray.map {
            val pebble = it.jsonObject
            RingPebble(pebble.int("day"), pebble.int("intensity"))
        }

    fun JsonObject.number(name: String) = getValue(name).jsonPrimitive.double

    private fun JsonObject.int(name: String) = getValue(name).jsonPrimitive.int

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    private fun piece(json: JsonObject): ClothPiece =
        when (val kind = json.text("kind")) {
            "band" -> band(json)
            "tongue" -> ClothTongue(TongueEnd.entries.single { it.slug == json.text("end") })
            "patch" ->
                ClothPatch(
                    radius = json.number("radius"),
                    shape = PatchShape.entries.single { it.slug == json.text("shape") },
                    threads = PatchThreads.entries.single { it.slug == json.text("threads") },
                    ground = PatchGround.entries.single { it.slug == json.text("ground") },
                    stitching = json.int("stitching"),
                    scallop =
                        json.getValue("scallop").takeUnless { it is JsonNull }?.jsonArray?.map { colour ->
                            colour.jsonArray.map { it.jsonPrimitive.int }
                        },
                    strokes = strokes(json.getValue("strokes")),
                )
            "sand" -> ClothSand(json.number("side"), pebbles(json.getValue("pebbles")))
            else -> error("no piece $kind")
        }

    private fun band(json: JsonObject) =
        ClothBand(
            width = json.number("width"),
            height = json.number("height"),
            centre = json.number("centre"),
            ends = json.getValue("ends").jsonPrimitive.boolean,
            marks =
                json.getValue("marks").jsonArray.map {
                    val mark = it.jsonObject
                    ClothMark(
                        x = mark.number("x"),
                        side = mark.number("side"),
                        strokes = strokes(mark.getValue("strokes")),
                        stitch = ClothStitch.entries.single { stitch -> stitch.slug == mark.text("stitch") },
                    )
                },
            names =
                json.getValue("names").takeUnless { it is JsonNull }?.jsonObject?.let { names ->
                    ClothStrip(
                        top = names.number("top"),
                        height = names.number("height"),
                        texts =
                            names.getValue("texts").jsonArray.map {
                                val name = it.jsonObject
                                ClothName(
                                    text = name.text("text"),
                                    x = name.number("x"),
                                    size = name["size"]?.jsonPrimitive?.double ?: ClothData.Name.SIZE,
                                )
                            },
                    )
                },
        )

    /** Where [actual] is not [expected], one line a value, with its path. */
    fun differences(
        path: String,
        expected: JsonElement,
        actual: JsonElement,
        tolerance: Double = TOLERANCE,
    ): List<String> =
        when {
            expected is JsonObject && actual is JsonObject ->
                if (expected.keys != actual.keys) {
                    listOf("$path: keys ${expected.keys} but ${actual.keys}")
                } else {
                    expected.keys.flatMap { differences("$path/$it", expected.getValue(it), actual.getValue(it), tolerance) }
                }
            expected is JsonArray && actual is JsonArray ->
                if (expected.size != actual.size) {
                    listOf("$path: ${expected.size} values but ${actual.size}")
                } else {
                    expected.indices.flatMap { differences("$path/$it", expected[it], actual[it], tolerance) }
                }
            expected is JsonPrimitive && actual is JsonPrimitive && same(expected, actual, tolerance) -> emptyList()
            else -> listOf("$path: $expected but $actual")
        }

    private fun same(
        expected: JsonPrimitive,
        actual: JsonPrimitive,
        tolerance: Double,
    ): Boolean {
        if (expected.isString || actual.isString || expected.booleanOrNull != null) return expected == actual
        val wanted = expected.doubleOrNull ?: return expected == actual
        val found = actual.doubleOrNull ?: return false
        return abs(wanted - found) <= tolerance
    }

    /** A value of Kotlin as the JSON the golden files speak. */
    fun json(value: Any?): JsonElement =
        when (value) {
            null -> JsonNull
            is JsonElement -> value
            is Number -> JsonPrimitive(value)
            is String -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is FloatArray -> JsonArray(value.map { JsonPrimitive(it.toDouble()) })
            is DoubleArray -> JsonArray(value.map { JsonPrimitive(it) })
            is List<*> -> JsonArray(value.map(::json))
            is Map<*, *> -> JsonObject(value.entries.associate { it.key as String to json(it.value) })
            else -> error("no JSON for $value")
        }
}
