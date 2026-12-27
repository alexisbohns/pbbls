package app.pbbls.android.core.common.stones

import kotlin.math.floor
import kotlin.math.sqrt

/*
 * Small pure helpers shared by the layouts, ported from `packages/stones/src/math.ts`. Their arithmetic is part of the
 * stones' look.
 */

fun smoothstep(
    from: Double,
    to: Double,
    value: Double,
): Double {
    val t = maxOf(0.0, minOf(1.0, (value - from) / (to - from)))
    return t * t * (3 - 2 * t)
}

/** Not `kotlin.math.hypot`, which ends in other bits. */
fun hypot(
    x: Double,
    y: Double,
    z: Double = 0.0,
): Double = sqrt(x * x + y * y + z * z)

/** Rises between [a] and [b], holds, falls between [c] and [d]. */
fun bump(
    value: Double,
    a: Double,
    b: Double,
    c: Double,
    d: Double,
): Double = smoothstep(a, b, value) * (1 - smoothstep(c, d, value))

/** A repeatable number in 0..1 from a seed and an index. `StrictMath`, so that the phone's sine is the JVM's. */
fun sineHash(
    seed: Double,
    index: Int,
    seedScale: Double = 127.1,
    indexScale: Double = 311.7,
): Double {
    val x = StrictMath.sin(seed * seedScale + index * indexScale) * 43758.5453
    return x - floor(x)
}

/** The shaders' `h11`, bit for bit, so a layout and its light agree. */
fun hash(value: Double): Double {
    fun mix(word: Int) = word * 1664525 + 1013904223
    // Through Long: JavaScript wraps to 32 bits where `toInt()` would saturate.
    var x = mix(floor(value.toFloat().toDouble() * 64 + 0.5).toLong().toInt())
    var y = mix(11)
    var z = mix(101)

    fun round() {
        x += y * z
        y += z * x
        z += x * y
    }
    round()
    x = x xor (x ushr 16)
    y = y xor (y ushr 16)
    z = z xor (z ushr 16)
    round()
    return (x ushr 8) / 16777216.0
}
