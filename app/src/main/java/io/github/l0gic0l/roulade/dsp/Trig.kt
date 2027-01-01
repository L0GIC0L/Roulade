package io.github.l0gic0l.roulade.dsp

import kotlin.math.abs

/**
 * Angles for a million pixels per frame. The functions of the standard library work in double precision and take most of the
 * time of a frame; these stay within a few millionths, which is far below what a phase can be measured to.
 */
internal object Trig {
    private const val PI = 3.1415927f
    private const val HALF_PI = 1.5707964f
    private const val INV_PI = 0.31830987f

    // Pi in two parts, so that taking whole turns off a large angle loses nothing.
    private const val PI_HIGH = 3.140625f
    private const val PI_LOW = 9.67653589793e-4f

    /** The angle of the point ([x], [y]) for a [y] that is not negative, from 0 to pi. Small angles keep their relative precision. */
    fun atan2Upper(y: Float, x: Float): Float {
        val ax = abs(x)
        if (y == 0f && ax == 0f) return 0f
        val steep = y > ax
        val a = if (steep) ax / y else y / ax
        val s = a * a
        var r = 0.0028236390f
        r = r * s - 0.0159569029f
        r = r * s + 0.0425049886f
        r = r * s - 0.0748900920f
        r = r * s + 0.1063479334f
        r = r * s - 0.1420273632f
        r = r * s + 0.1999269575f
        r = r * s - 0.3333310187f
        r = r * s * a + a
        if (steep) r = HALF_PI - r
        return if (x < 0f) PI - r else r
    }

    /** How many half turns to take off [angle], which is not negative, to be within a quarter turn of zero. */
    fun halfTurns(angle: Float): Int = (angle * INV_PI + 0.5f).toInt()

    fun rest(angle: Float, halfTurns: Int): Float = angle - halfTurns * PI_HIGH - halfTurns * PI_LOW

    /** Sine within a quarter turn of zero. */
    fun sin(t: Float): Float {
        val s = t * t
        return t + t * s * (-1.6666667e-1f + s * (8.3333333e-3f + s * (-1.9841270e-4f + s * (2.7557319e-6f - s * 2.5052108e-8f))))
    }

    /** Cosine within a quarter turn of zero. */
    fun cos(t: Float): Float {
        val s = t * t
        return 1f + s * (-0.5f + s * (4.1666667e-2f + s * (-1.3888889e-3f + s * (2.4801587e-5f + s * (-2.7557319e-7f + s * 2.0876757e-9f)))))
    }
}
