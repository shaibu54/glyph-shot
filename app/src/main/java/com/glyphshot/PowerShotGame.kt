package com.glyphshot

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure game logic for Power Shot — no Android dependencies (unit-testable).
 *
 * A cannon sits bottom-left. You hold the Glyph Button to charge [power] (0..1), then
 * release to fire a 45° projectile. Range scales with power, so you must judge the charge
 * to land on the target. Hit -> score++ and a new, harder target. Miss -> game over.
 */
class PowerShotGame(
    val size: Int = 25,
    val groundY: Int = 20,
    val cannonX: Int = 2,
) {
    val cannonY = groundY
    private val rMax = (size - 1 - cannonX).toFloat() // furthest reachable column
    private val gravity = 0.5f

    var targetX = 0; private set
    var tol = 2; private set          // half-width of the target (cells)
    var power = 0f                    // 0..1, driven by the service while charging
    var score = 0; private set
    var best = 0; private set
    var gameOver = false; private set

    init { reset() }

    @Synchronized
    fun reset() {
        score = 0
        gameOver = false
        power = 0f
        newTarget()
    }

    private fun newTarget() {
        tol = (2 - score / 3).coerceAtLeast(0)        // shrinks as you climb
        val minX = cannonX + 5
        val maxX = size - 1 - tol
        targetX = if (maxX <= minX) maxX else Random.nextInt(minX, maxX + 1)
        power = 0f
    }

    /** A fired shot: the cells it passes through, where it landed, and whether it hit. */
    data class Shot(val points: List<Pair<Int, Int>>, val landingX: Int, val hit: Boolean)

    /** Simulate a 45° projectile for power [p] (0..1). */
    @Synchronized
    fun fire(p: Float): Shot {
        val pw = p.coerceIn(0f, 1f)
        val range = pw * rMax
        val v = sqrt(range * gravity)      // 45°: range == v^2 / g
        val inv = 0.70710677f              // 1/sqrt(2)
        var vx = v * inv
        var vy = -v * inv                  // up is negative y
        var x = cannonX.toFloat()
        var y = groundY.toFloat()
        val dt = 0.5f
        val pts = ArrayList<Pair<Int, Int>>()
        var guard = 0
        while (guard++ < 400) {
            x += vx * dt
            y += vy * dt
            vy += gravity * dt
            val ix = x.toInt()
            val iy = y.toInt()
            if (iy in 0 until size && ix in 0 until size) {
                val cell = ix to iy
                if (pts.isEmpty() || pts.last() != cell) pts.add(cell)
            }
            if (y >= groundY) break
            if (x > size + 2) break
        }
        val landingX = x.toInt().coerceIn(0, size - 1)
        val hit = abs(landingX - targetX) <= tol
        return Shot(pts, landingX, hit)
    }

    @Synchronized
    fun applyResult(hit: Boolean) {
        if (hit) {
            score++
            best = maxOf(best, score)
            newTarget()
        } else {
            gameOver = true
            best = maxOf(best, score)
        }
    }
}
