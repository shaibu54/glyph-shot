package com.glyphshot

import android.content.Context
import com.nothing.ketchum.GlyphMatrixManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Glyph Toy: "Power Shot". Hold the Glyph Button to charge, release to fire a projectile
 * at the target. Hold-to-charge / release-to-fire maps to action_down / action_up, which
 * the toy receives reliably (a short tap would instead cycle toys, so we never rely on it).
 *
 * The current score is always shown at the top. On a miss the scene dims to gray, GAME /
 * OVER and the score are drawn, then the game auto-restarts after a few seconds (or sooner
 * if the player holds to start a new round).
 */
class GlyphShotService : GlyphMatrixService("Glyph-Shot") {

    private val game = PowerShotGame()
    private var scope: CoroutineScope? = null
    private var chargeJob: Job? = null
    private var gameOverJob: Job? = null
    private var gmm: GlyphMatrixManager? = null

    @Volatile private var inFlight = false

    override fun performOnServiceConnected(context: Context, glyphMatrixManager: GlyphMatrixManager) {
        gmm = glyphMatrixManager
        game.reset()
        scope = CoroutineScope(Dispatchers.Default)
        pushScene(showCharge = false)
    }

    override fun performOnServiceDisconnected(context: Context) {
        chargeJob?.cancel()
        gameOverJob?.cancel()
        scope?.cancel()
        scope = null
        gmm = null
    }

    // action_down: a short tap is consumed by the OS to switch toys, so we do nothing here
    // and wait for the long-press event before charging (quick taps then never fire).
    override fun onTouchPointPressed() { /* no-op: charging starts on long press */ }

    // EVENT_CHANGE: the system fires this once it has registered the long press (right after
    // its on-screen "3 dots" feedback). That's exactly when we begin charging.
    override fun onTouchPointLongPress() {
        if (inFlight || chargeJob != null) return
        if (game.gameOver) {
            gameOverJob?.cancel()
            game.reset()
        }
        startCharging()
    }

    // Button released -> fire the charged shot.
    override fun onTouchPointReleased() {
        if (inFlight) return
        val charging = chargeJob != null
        chargeJob?.cancel()
        chargeJob = null
        if (charging) fireShot() else pushScene(showCharge = false)
    }

    private fun startCharging() {
        val s = scope ?: return
        chargeJob?.cancel()
        game.power = 0f
        chargeJob = s.launch {
            var dir = 1f                       // power sweeps up, then back down, looping
            while (isActive) {
                var p = game.power + dir * CHARGE_STEP
                if (p >= 1f) {
                    p = 1f; dir = -1f
                } else if (p <= 0f) {
                    p = 0f; dir = 1f
                }
                game.power = p
                pushScene(showCharge = true)
                delay(CHARGE_TICK_MS)
            }
        }
    }

    private fun fireShot() {
        val s = scope ?: return
        inFlight = true
        s.launch {
            val shot = game.fire(game.power)
            val trail = ArrayList<Pair<Int, Int>>()
            for (pt in shot.points) {
                trail.add(pt)
                pushFrame(projectile = pt, trail = trail)
                delay(FLIGHT_TICK_MS)
            }
            when (game.applyShot(shot)) {
                PowerShotGame.Outcome.HIT -> {
                    flashAt(shot.landingX)
                    pushScene(showCharge = false)
                }
                PowerShotGame.Outcome.LEVEL_CLEARED -> {
                    flashAt(shot.landingX)
                    levelClearFlash()
                    pushScene(showCharge = false)
                }
                PowerShotGame.Outcome.MISS -> {
                    showGameOver()
                    scheduleAutoRestart()
                }
            }
            game.power = 0f
            inFlight = false
        }
    }

    /** After the game ends, restart automatically unless the player already did. */
    private fun scheduleAutoRestart() {
        val s = scope ?: return
        gameOverJob?.cancel()
        gameOverJob = s.launch {
            delay(AUTO_RESTART_MS)
            if (game.gameOver && !inFlight) {
                game.reset()
                pushScene(showCharge = false)
            }
        }
    }

    // ---- rendering -----------------------------------------------------------

    private fun renderArray(
        showCharge: Boolean,
        projectile: Pair<Int, Int>?,
        trail: List<Pair<Int, Int>>,
        tint: Int = -1,
        hud: Boolean = true,
    ): IntArray {
        val n = game.size
        val a = IntArray(n * n)
        // When tint >= 0, every lit cell is drawn at that single brightness (the grayed-out
        // game-over scene). Otherwise each element keeps its own brightness.
        fun px(x: Int, y: Int, v: Int) {
            if (x in 0 until n && y in 0 until n) a[y * n + x] = if (tint >= 0) tint else v
        }

        // ground
        for (x in 0 until n) px(x, game.groundY, DIM)
        // cannon (a little post)
        px(game.cannonX, game.groundY, BRIGHT)
        px(game.cannonX, game.groundY - 1, BRIGHT)
        // targets: bright span on the ground + a tick above each remaining one
        for (t in game.targets) {
            if (t.hit) continue
            for (x in (t.x - t.tol)..(t.x + t.tol)) px(x, game.groundY, BRIGHT)
            px(t.x, game.groundY - 1, MID)
            px(t.x, game.groundY - 2, MID)
        }
        // charge meter on the left, capped to the visible LEDs of that column so the fill
        // maps exactly onto cells that exist (it oscillates up and down until release)
        if (showCharge) {
            val span = CHARGE_BOTTOM - CHARGE_TOP + 1
            val h = (game.power * span).roundToInt().coerceIn(0, span)
            for (k in 0 until h) px(CHARGE_X, CHARGE_BOTTOM - k, BRIGHT)
        }
        // projectile trail then head
        for (t in trail) px(t.first, t.second, DIM)
        projectile?.let { px(it.first, it.second, BRIGHT) }
        // persistent score at the top (drawn untinted)
        if (hud) drawCentered(a, game.score.toString(), HUD_Y, HUD)
        return a
    }

    private fun pushScene(showCharge: Boolean) {
        val manager = gmm ?: return
        runCatching { manager.setMatrixFrame(renderArray(showCharge, null, emptyList())) }
    }

    private fun pushFrame(projectile: Pair<Int, Int>, trail: List<Pair<Int, Int>>) {
        val manager = gmm ?: return
        runCatching { manager.setMatrixFrame(renderArray(false, projectile, trail)) }
    }

    /** Brief burst at the landing column to celebrate a hit. */
    private suspend fun flashAt(x: Int) {
        val manager = gmm ?: return
        val n = game.size
        repeat(2) {
            val a = renderArray(false, null, emptyList())
            for (dy in -2..0) for (dx in -1..1) {
                val px = x + dx; val py = game.groundY + dy
                if (px in 0 until n && py in 0 until n) a[py * n + px] = BRIGHT
            }
            runCatching { manager.setMatrixFrame(a) }
            delay(110)
            runCatching { manager.setMatrixFrame(renderArray(false, null, emptyList())) }
            delay(90)
        }
    }

    /** Level cleared: a quick double pulse of the whole ground line. */
    private suspend fun levelClearFlash() {
        val manager = gmm ?: return
        val n = game.size
        repeat(2) {
            val a = renderArray(false, null, emptyList())
            for (x in 0 until n) a[game.groundY * n + x] = BRIGHT
            runCatching { manager.setMatrixFrame(a) }
            delay(90)
            runCatching { manager.setMatrixFrame(renderArray(false, null, emptyList())) }
            delay(70)
        }
    }

    /** On game over: faint gray scene with GAME / OVER and the final score. */
    private fun showGameOver() {
        val manager = gmm ?: return
        val a = renderArray(false, null, emptyList(), tint = GAME_OVER_SCENE, hud = false)
        drawCentered(a, "GAME", 3, BRIGHT)
        drawCentered(a, "OVER", 9, BRIGHT)
        drawCentered(a, game.score.toString(), 15, BRIGHT)
        runCatching { manager.setMatrixFrame(a) }
    }

    // ---- tiny 3x5 dot font ----------------------------------------------------

    private fun setCell(a: IntArray, x: Int, y: Int, v: Int) {
        val n = game.size
        if (x in 0 until n && y in 0 until n) a[y * n + x] = v
    }

    /** Draw [text] with its left edge at [startX], top at [y]. */
    private fun drawText(a: IntArray, text: String, startX: Int, y: Int, v: Int) {
        var x = startX
        for (ch in text) {
            val glyph = FONT[ch]
            if (glyph != null) {
                for (r in 0 until 5) for (c in 0 until 3) {
                    if (glyph[r][c] == '1') setCell(a, x + c, y + r, v)
                }
            }
            x += GLYPH_W + 1
        }
    }

    private fun drawCentered(a: IntArray, text: String, y: Int, v: Int) {
        val width = text.length * (GLYPH_W + 1) - 1
        drawText(a, text, (game.size - width) / 2, y, v)
    }

    private companion object {
        const val BRIGHT = 2047
        const val MID = 900
        const val DIM = 350
        const val HUD = 700               // persistent top score
        const val HUD_Y = 1
        // charge meter column + the visible row range of that column on the round matrix
        const val CHARGE_X = 1
        const val CHARGE_BOTTOM = 17
        const val CHARGE_TOP = 7
        const val GAME_OVER_SCENE = 150   // faint scene behind the GAME OVER text
        const val CHARGE_STEP = 0.029f    // ~1.4s for a full charge at 40ms ticks
        const val CHARGE_TICK_MS = 40L
        const val FLIGHT_TICK_MS = 45L
        const val AUTO_RESTART_MS = 2500L
        const val GLYPH_W = 3

        // 3x5 pixel font for the digits and the few letters we need (GAME OVER).
        val FONT: Map<Char, Array<String>> = mapOf(
            '0' to arrayOf("111", "101", "101", "101", "111"),
            '1' to arrayOf("010", "110", "010", "010", "111"),
            '2' to arrayOf("111", "001", "111", "100", "111"),
            '3' to arrayOf("111", "001", "111", "001", "111"),
            '4' to arrayOf("101", "101", "111", "001", "001"),
            '5' to arrayOf("111", "100", "111", "001", "111"),
            '6' to arrayOf("111", "100", "111", "101", "111"),
            '7' to arrayOf("111", "001", "010", "010", "010"),
            '8' to arrayOf("111", "101", "111", "101", "111"),
            '9' to arrayOf("111", "101", "111", "001", "111"),
            'G' to arrayOf("111", "100", "101", "101", "111"),
            'A' to arrayOf("010", "101", "111", "101", "101"),
            'M' to arrayOf("101", "111", "111", "101", "101"),
            'E' to arrayOf("111", "100", "111", "100", "111"),
            'O' to arrayOf("111", "101", "101", "101", "111"),
            'V' to arrayOf("101", "101", "101", "101", "010"),
            'R' to arrayOf("111", "101", "111", "110", "101"),
        )
    }
}
