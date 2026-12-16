package ai.nexus.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** Jarvis's look in one place: true OLED black, hairline glass, and an iridescent violet-to-cyan light. */
object Theme {
    const val BG = 0xFF000000.toInt()
    const val SURFACE = 0xFF0C0C10.toInt()
    const val SURFACE_HI = 0xFF16161C.toInt()
    const val CARD_GLASS = 0xF5050507.toInt()
    const val LINE = 0x1AFFFFFF
    const val TEXT = 0xFFF6F6F8.toInt()
    const val TEXT_DIM = 0xFF9C9CA8.toInt()
    const val TEXT_FAINT = 0xFF5E5E6A.toInt()
    const val ACCENT = 0xFF9A8CFF.toInt()
    const val ACCENT_DEEP = 0xFF5B48E8.toInt()
    const val ON_ACCENT = 0xFF0A0614.toInt()
    const val GOOD = 0xFF5CF2B4.toInt()
    const val BAD = 0xFFFF5C78.toInt()
    const val WARN = 0xFFFFC452.toInt()

    /** The three lights of the aurora: violet, azure, mint. */
    const val AURORA_A = 0xFF8F7BFF.toInt()
    const val AURORA_B = 0xFF46C8FF.toInt()
    const val AURORA_C = 0xFF62F5CF.toInt()

    /** Black glass with a one-pixel iridescent rim (violet → azure → mint), for the island and hero cards. */
    fun island(radius: Float, rim: Float, fill: Int = CARD_GLASS): android.graphics.drawable.Drawable {
        val edge = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x8C8F7BFF.toInt(), 0x5546C8FF, 0x8062F5CF.toInt())).apply { cornerRadius = radius }
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(fill, Color.argb(Color.alpha(fill), 0, 0, 0))).apply { cornerRadius = (radius - rim).coerceAtLeast(0f) }
        return android.graphics.drawable.LayerDrawable(arrayOf(edge, body)).apply { val i = rim.toInt().coerceAtLeast(1); setLayerInset(1, i, i, i, i) }
    }

    val bold: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)

    fun Context.dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
    fun Context.dp(v: Int): Int = dp(v.toFloat())

    fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

    fun ripple(content: GradientDrawable, rippleColor: Int = 0x33FFFFFF) = RippleDrawable(ColorStateList.valueOf(rippleColor), content, null)

    fun Context.text(size: Float, color: Int = TEXT, face: Typeface = regular, text: CharSequence? = null) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        typeface = face
        includeFontPadding = false
        text?.let { this.text = it }
        setLineSpacing(0f, 1.12f)
    }

    /** Small caps label: "LISTENING", "DONE". */
    fun Context.label(text: String = "", color: Int = TEXT_DIM) = text(11.5f, color, bold, text).apply { letterSpacing = 0.12f; isAllCaps = true }

    /** A rounded pill button. [filled] for the main action. */
    fun Context.chip(text: String, filled: Boolean = false, color: Int = ACCENT, onClick: () -> Unit) = text(14f, if (filled) ON_ACCENT else color, bold, text).apply {
        gravity = Gravity.CENTER
        val r = dp(20).toFloat()
        background = ripple(if (filled) rounded(color, r) else rounded(0x14FFFFFF, r, dp(1), (color and 0x00FFFFFF) or 0x66000000))
        setPadding(dp(16), dp(10), dp(16), dp(10))
        minWidth = dp(64)
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun Context.surface(radius: Float = 22f, color: Int = SURFACE) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(color, dp(radius).toFloat(), dp(1), LINE)
    }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }

    fun View.gone(g: Boolean) { visibility = if (g) View.GONE else View.VISIBLE }

    fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
}
