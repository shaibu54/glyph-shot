package com.glyphshot

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure game logic for Power Shot — no Android dependencies (unit-testable).
 *
 * A cannon sits bottom-left. You hold the Glyph Button to charge [power] (0..1), then
 * release to fire a 45° projectile. Range scales with power, so you must judge the charge.
 *
 * A *level* has one or more [targets]; every shot must land on a remaining target. Clear
 * them all to advance the level (higher levels add targets and shrink them). Land where
 * there is no target -> game over.
 */
class PowerShotGame(
    val size: Int = 25,
    val groundY: Int = 20,
    val cannonX: Int = 2,
) {
    val cannonY = groundY
    // The round matrix clips the far corners, so the ground is only visible out to about
    // here. Keep targets and shots within it (was size-1, which spawned targets in the
    // dead zone once tol shrank with score).
    private val maxReach = size - 4                   // rightmost visible column (~21)
    private val rMax = (maxReach - cannonX).toFloat() // power=1 lands at maxReach
    private val gravity = 0.5f

    data class Target(val x: Int, val tol: Int, var hit: Boolean = false)

    val targets = ArrayList<Target>()
    var level = 1; private set
    var power = 0f                    // 0..1, driven by the service while charging
    var score = 0; private set       // levels cleared (one per fully-cleared level)
    var best = 0; private set
    var gameOver = false; private set

    init { reset() }

    @Synchronized
    fun reset() {
        score = 0
        level = 0                     // newLevel() bumps to 1
        gameOver = false
        power = 0f
        targets.clear()
        newLevel()
    }

    // Max targets a level MAY have (the actual count is random in 1..max):
    // 1 up to level 7, up to 2 from level 8, up to 3 from level 15. Never more than 3.
    private fun maxTargetsFor(lvl: Int) = when {
        lvl >= 15 -> MAX_TARGETS
        lvl >= 8 -> 2
        else -> 1
    }

    // Targets shrink as levels climb (tol = half-width): 2 -> 1 -> 0 (single-cell "smalls").
    // Shrink is staged so it doesn't coincide with the 2-target debut at level 8.
    private fun tolFor(lvl: Int) = when {
        lvl >= 12 -> 0
        lvl >= 6 -> 1
        else -> 2
    }

    private fun newLevel() {
        level += 1
        power = 0f
        val count = Random.nextInt(1, maxTargetsFor(level) + 1)   // random 1..max for the level
        val tol = tolFor(level)
        val lo = cannonX + 5
        val hi = maxReach - tol
        val gap = 2 * tol + 2                 // keep target spans from touching
        targets.clear()
        var attempts = 0
        while (targets.size < count && attempts++ < 300) {
            val x = if (hi <= lo) lo else Random.nextInt(lo, hi + 1)
            if (targets.all { abs(it.x - x) >= gap }) targets.add(Target(x, tol))
        }
        if (targets.size < count) {           // range too tight -> space them evenly
            targets.clear()
            for (i in 0 until count) {
                val x = if (count == 1) (lo + hi) / 2 else lo + (hi - lo) * i / (count - 1)
                targets.add(Target(x, tol))
            }
        }
    }

    /** A fired shot: the cells it passed through, where it landed, and which target it hit (-1 = miss). */
    data class Shot(val points: List<Pair<Int, Int>>, val landingX: Int, val hitIndex: Int)

    enum class Outcome { MISS, HIT, LEVEL_CLEARED }

    /** Simulate a 45° projectile for power [p] (0..1) and resolve which target (if any) it hits. */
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
            if (y >= groundY || x > size + 2) break
        }
        val landingX = x.toInt().coerceIn(0, size - 1)
        var idx = -1
        var bestD = Int.MAX_VALUE
        targets.forEachIndexed { i, t ->
            if (!t.hit) {
                val d = abs(landingX - t.x)
                if (d <= t.tol && d < bestD) { bestD = d; idx = i }
            }
        }
        return Shot(pts, landingX, idx)
    }

    @Synchronized
    fun applyShot(shot: Shot): Outcome {
        if (shot.hitIndex < 0) {
            gameOver = true
            best = maxOf(best, score)
            return Outcome.MISS
        }
        targets[shot.hitIndex].hit = true
        return if (targets.all { it.hit }) {
            score++                       // count one only when the whole level is cleared
            best = maxOf(best, score)
            newLevel()
            Outcome.LEVEL_CLEARED
        } else {
            Outcome.HIT
        }
    }

    companion object {
        const val MAX_TARGETS = 3
    }
}
