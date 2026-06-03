package com.glyphshot

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Minimal info screen styled after Nothing's design language:
 * pure black, monochrome white monospace type, a single red accent.
 * The game itself lives on the back Glyph Matrix as a Glyph Toy.
 */
class MainActivity : Activity() {

    private val nothingRed = Color.parseColor("#D71921")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(40), dp(56), dp(40), dp(56))
        }

        val title = TextView(this).apply {
            text = "GLYPH SHOT"
            setTextColor(Color.WHITE)
            textSize = 30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.30f
            gravity = Gravity.CENTER
        }

        // red accent rule
        val accent = TextView(this).apply {
            setBackgroundColor(nothingRed)
        }
        val accentLp = LinearLayout.LayoutParams(dp(48), dp(3)).apply {
            topMargin = dp(18)
            bottomMargin = dp(28)
        }

        val body = TextView(this).apply {
            text = buildString {
                appendLine("ENABLE UNDER")
                appendLine("Settings › Glyph Interface › Glyph Toys › Power Shot")
                appendLine()
                appendLine("FLIP THE PHONE OVER — GLYPH BUTTON")
                appendLine()
                appendLine("HOLD    charge power")
                appendLine("RELEASE   fire at the target")
                appendLine("MISS    hold again for a new round")
                appendLine()
                append("Short press switches toys, so you play by holding.")
            }
            setTextColor(Color.parseColor("#CCCCCC"))
            textSize = 13f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.05f
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        root.addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        root.addView(accent, accentLp)
        root.addView(body, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))

        setContentView(root, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
