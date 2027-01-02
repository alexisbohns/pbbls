package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.cloth.GoldenCloth.number
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every plan of `packages/cloth/golden/plans.json`. A number off means the port moved, never the number. */
class ClothPlanGoldenTest {
    private val planner = ClothPlanner(clothLines())

    @Test
    fun `every golden plan is answered`() {
        assertEquals(125, GoldenCloth.plans.size)
        val wrong =
            GoldenCloth.plans.flatMap { golden ->
                val name = golden.getValue("piece").jsonPrimitive.content
                val density = golden.number("density")
                val night = golden.getValue("night").jsonPrimitive.boolean
                val plan = planner.of(GoldenCloth.pieces.getValue(name), density, night)
                val path = "$name at $density${if (night) " by night" else ""}"
                differencesOf(path, golden, plan)
            }
        assertEquals("${wrong.size} wrong", "", wrong.take(40).joinToString("\n"))
    }

    private fun differencesOf(
        path: String,
        golden: JsonObject,
        plan: ClothPlan,
    ): List<String> {
        val said = listOf("material", "width", "height", "pad", "perPoint", "columns", "unsewn")
        val found =
            mapOf(
                "material" to plan.material.slug,
                "width" to plan.width,
                "height" to plan.height,
                "pad" to plan.pad,
                "perPoint" to plan.perPoint,
                "columns" to
                    plan.columns.map { column ->
                        mapOf(
                            "x" to column.x,
                            "width" to column.width,
                            "drawn" to mapOf("x" to column.drawnX, "width" to column.drawnWidth, "height" to column.drawnHeight),
                            "letters" to
                                column.letters?.let {
                                    mapOf(
                                        "x" to it.x,
                                        "y" to it.y,
                                        "width" to it.width,
                                        "height" to it.height,
                                    )
                                },
                        )
                    },
                "unsewn" to plan.unsewn,
            )
        val wrong =
            GoldenCloth.differences(path, JsonObject(said.associateWith(golden::getValue)), GoldenCloth.json(found)).toMutableList()

        val uniforms = golden.getValue("uniforms").jsonArray
        wrong +=
            GoldenCloth.differences(
                "$path/uniforms",
                uniforms,
                JsonArray(plan.columns.mapIndexed { i, column -> uniformsAs(uniforms.getOrNull(i)?.jsonObject, column) }),
            )
        wrong += threadDifferences("$path/thread", golden.getValue("thread"), plan.thread)
        wrong += outlineDifferences("$path/outline", golden.getValue("outline"), plan.outline)
        return wrong
    }

    /** A column's uniforms as [golden] writes them: a number alone where it has one. */
    private fun uniformsAs(
        golden: JsonObject?,
        column: ClothColumn,
    ): JsonElement {
        assertEquals(
            "a uniform said twice",
            column.uniforms.size,
            column.uniforms
                .map { it.name }
                .toSet()
                .size,
        )
        return JsonObject(
            column.uniforms.associate { uniform ->
                val alone = golden?.get(uniform.name).let { it != null && it !is JsonArray } && uniform.values.size == 1
                uniform.name to GoldenCloth.json(if (alone) uniform.values[0] else uniform.values)
            },
        )
    }

    private fun threadDifferences(
        path: String,
        index: JsonElement,
        table: ClothTable?,
    ): List<String> {
        if (index is JsonNull || table == null) {
            return if (index is JsonNull && table == null) emptyList() else listOf("$path: $index but ${table?.width}")
        }
        val golden = GoldenCloth.threads[index.jsonPrimitive.int]
        val row = table.width * 4
        val floats = table.floats
        val fields =
            if ("floats" in golden) {
                mapOf("floats" to floats)
            } else {
                mapOf(
                    "first" to floats.copyOf(row),
                    "last" to floats.copyOfRange((table.height - 1) * row, floats.size),
                    "sums" to
                        DoubleArray(row) { column ->
                            (0 until table.height).fold(0.0) { sum, y -> sum + floats[y * row + column] }
                        },
                )
            }
        assertEquals(path, table.height * row, floats.size)
        return GoldenCloth.differences(path, golden, GoldenCloth.json(mapOf("width" to table.width, "height" to table.height) + fields))
    }

    private fun outlineDifferences(
        path: String,
        index: JsonElement,
        outline: FloatArray?,
    ): List<String> {
        if (index is JsonNull || outline == null) {
            return if (index is JsonNull && outline == null) emptyList() else listOf("$path: $index but ${outline?.size}")
        }
        return GoldenCloth.differences(path, GoldenCloth.outlines[index.jsonPrimitive.int], GoldenCloth.json(outline))
    }
}
