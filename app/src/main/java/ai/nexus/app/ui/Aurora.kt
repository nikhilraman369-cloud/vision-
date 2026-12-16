package ai.nexus.app.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import ai.nexus.app.listen.Stage

/**
 * The aurora's three lights for each moment: violet, azure and mint while listening and working; amber when Jarvis
 * needs you; mint-green when done; red when it couldn't. Colours glide toward the new palette, so a change of stage
 * feels like light shifting rather than a switch flipping.
 */
class AuroraPalette {
    /** Current colours as 0..1 floats: r, g, b of A, then B, then C. */
    val rgb = FloatArray(9)
    private var started = false

    private var gap = 1f

    fun step(stage: Stage, ok: Boolean, k: Float = 0.08f) {
        val goal = target(stage, ok)
        var most = 0f
        for (i in 0 until 3) {
            val g = goal[i]
            val want = floatArrayOf(Color.red(g) / 255f, Color.green(g) / 255f, Color.blue(g) / 255f)
            for (j in 0 until 3) {
                val n = i * 3 + j
                rgb[n] = if (!started) want[j] else rgb[n] + (want[j] - rgb[n]) * k
                most = maxOf(most, kotlin.math.abs(want[j] - rgb[n]))
            }
        }
        gap = most
        started = true
    }

    /** True while the colours are still gliding toward the current stage's palette. */
    fun settling(): Boolean = gap > 0.004f

    /** Colour [i] (0, 1 or 2) as an ARGB int with [alpha]. */
    fun color(i: Int, alpha: Int = 255): Int = Color.argb(alpha, (rgb[i * 3] * 255).toInt(), (rgb[i * 3 + 1] * 255).toInt(), (rgb[i * 3 + 2] * 255).toInt())

    companion object {
        fun target(stage: Stage, ok: Boolean): IntArray = when (stage) {
            Stage.RESULT -> if (ok) intArrayOf(Theme.AURORA_C, 0xFF2FD6A0.toInt(), Theme.AURORA_B) else intArrayOf(0xFFFF5C78.toInt(), 0xFFB3364F.toInt(), 0xFFFF8A9E.toInt())
            Stage.CONFIRM, Stage.CHOOSE -> intArrayOf(0xFFFFC452.toInt(), 0xFFFF8A4C.toInt(), 0xFFFF5C9A.toInt())
            else -> intArrayOf(Theme.AURORA_A, Theme.AURORA_B, Theme.AURORA_C)
        }
    }
}

/**
 * The living orb as a painter (Android 13+, on the GPU): a sphere of flowing aurora light with a soft halo. It breathes
 * at rest, its edge ripples with your voice and it swirls faster while working. [draw] returns false where it can't run
 * (older Android, software canvas), so callers draw their classic orb instead. [fade] is where the halo has faded
 * to nothing, as a share of the drawn square (0.5 reaches its edge), so a small window never cuts the glow off hard.
 */
class AuroraOrb {
    private val shader: Any? = if (Build.VERSION.SDK_INT >= 33) runCatching { android.graphics.RuntimeShader(ORB_SHADER) }.getOrNull() else null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val palette = AuroraPalette()
    private var work = 0f
    private var clock = 0f
    private var last = 0L

    /** True where the GPU orb can be drawn on [c]. */
    fun available(c: Canvas): Boolean = Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated && shader != null

    fun draw(c: Canvas, left: Float, top: Float, w: Float, h: Float, stage: Stage, ok: Boolean, level: Float, fade: Float = 0.5f): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated) return false
        val sh = shader as? android.graphics.RuntimeShader ?: return false
        return runCatching {
            val ms = SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0.016f else ((ms - last) / 1000f).coerceIn(0f, 0.05f)
            last = ms
            palette.step(stage, ok)
            work += ((if (stage == Stage.WORKING) 1f else 0f) - work) * 0.06f
            val lv = when (stage) { Stage.LISTENING -> level; Stage.WORKING -> 0.25f; else -> 0f }.coerceIn(0f, 1f)
            clock += dt * (1f + 2.2f * work + 1.5f * lv)
            val p = palette.rgb
            sh.setFloatUniform("uRes", w, h)
            sh.setFloatUniform("uTime", clock)
            sh.setFloatUniform("uLevel", lv)
            sh.setFloatUniform("uWork", work)
            sh.setFloatUniform("uFade", fade)
            sh.setFloatUniform("uA", p[0], p[1], p[2])
            sh.setFloatUniform("uB", p[3], p[4], p[5])
            sh.setFloatUniform("uC", p[6], p[7], p[8])
            paint.shader = sh
            c.save(); c.translate(left, top); c.drawRect(0f, 0f, w, h, paint); c.restore()
            true
        }.getOrDefault(false)
    }
}

/**
 * The orb: a sphere of slowly flowing aurora light with a specular highlight and an exponential halo. Its edge wobbles
 * with the voice level and it swirls while working.
 */
internal const val ORB_SHADER = """
uniform float2 uRes;
uniform float uTime;
uniform float uLevel;
uniform float uWork;
uniform float uFade;
uniform float3 uA;
uniform float3 uB;
uniform float3 uC;

half4 main(float2 p) {
    float s = min(uRes.x, uRes.y);
    float2 uv = (p - 0.5 * uRes) / s;
    float r = length(uv);
    float ang = atan(uv.y, uv.x);
    float t = uTime;
    float R = 0.265 + 0.010 * sin(t * 1.4) + 0.05 * uLevel;
    float wob = sin(ang * 3.0 + t * 1.3) * 0.55 + sin(ang * 5.0 - t * 2.1) * 0.30 + sin(ang * 9.0 + t * 3.3) * 0.15;
    float edge = R + wob * (0.005 + 0.040 * uLevel + 0.006 * uWork);
    float body = smoothstep(edge + 0.005, edge - 0.005, r);
    float2 q = uv * 4.2;
    float flow = sin(q.x + t * 0.7 + sin(q.y * 1.3 - t * 0.9) * 1.6) + sin(q.y * 1.1 - t * 0.6 + sin(q.x * 1.7 + t * 0.8) * 1.4);
    flow = clamp(flow * 0.25 + 0.5, 0.0, 1.0);
    float swirl = sin(ang * 2.0 + r * 10.0 - t * (1.0 + 4.0 * uWork)) * 0.5 + 0.5;
    float3 col = mix(uA, uB, flow);
    col = mix(col, uC, swirl * 0.45);
    float depth = clamp(1.0 - r / max(edge, 0.001), 0.0, 1.0);
    float rim = smoothstep(0.82, 1.0, 1.0 - depth);
    float3 inner = col * (0.30 + 0.70 * pow(depth, 0.55)) + col * rim * 0.65;
    float spec = smoothstep(0.15, 0.0, length(uv - float2(-0.085, -0.10)));
    inner += float3(1.0, 1.0, 1.0) * spec * 0.30;
    float d = max(r - edge, 0.0);
    float glow = exp(-d * (15.0 - 6.0 * uLevel)) * (0.40 + 0.45 * uLevel + 0.15 * uWork);
    float3 halo = mix(uA, uB, 0.5 + 0.5 * sin(ang + t * 0.8)) * glow;
    float3 c = inner * body + halo * (1.0 - body);
    float a = clamp(body + glow * (1.0 - body), 0.0, 1.0);
    float fade = smoothstep(uFade, uFade * 0.78, r);
    return half4(half3(c * fade), half(a * fade));
}
"""

/**
 * The screen-edge glow: a ribbon of aurora light hugging the display's rounded corners. A crisp line sits on the very
 * edge with a soft bloom fading inward; colours flow around the screen, a brighter shimmer travels along it, and the
 * ribbon swells with your voice. Output is premultiplied; everything away from the edge is transparent.
 */
internal const val EDGE_SHADER = """
uniform float2 uRes;
uniform float uTime;
uniform float uGlow;
uniform float uWidth;
uniform float uRadius;
uniform float uLevel;
uniform float uSpeed;
uniform float3 uA;
uniform float3 uB;
uniform float3 uC;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 p) {
    float2 c = uRes * 0.5;
    float d = -box(p - c, c, uRadius);
    float w = uWidth * (0.62 + 0.55 * uLevel);
    if (d > w * 3.2 || d < -2.0) { return half4(0.0); }
    float2 q = (p - c) / c;
    float ang = atan(q.y, q.x);
    float t = uTime;
    float f1 = sin(ang * 2.0 - t * 1.1 * uSpeed) * 0.5 + 0.5;
    float f2 = sin(ang * 3.0 + t * 0.8 * uSpeed + 1.7) * 0.5 + 0.5;
    float3 col = mix(uA, uB, f1);
    col = mix(col, uC, f2 * 0.65);
    float wave = 1.0 + 0.18 * sin(ang * 5.0 + t * 2.3) * (0.4 + uLevel);
    float dd = max(d, 0.0);
    float core = exp(-dd / (w * 0.10 * wave));
    float soft = exp(-dd / (w * 0.55 * wave));
    float sweep = pow(sin(ang - t * 1.6 * uSpeed) * 0.5 + 0.5, 8.0);
    col = col + sweep * 0.30;
    float a = (core * 0.95 + soft * 0.50) * uGlow * (0.88 + 0.35 * sweep);
    a = clamp(a, 0.0, 1.0);
    return half4(half3(min(col, float3(1.0)) * a), half(a));
}
"""
