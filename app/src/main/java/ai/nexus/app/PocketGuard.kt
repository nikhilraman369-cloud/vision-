package ai.nexus.app

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Knows when the phone is in a pocket: the lock screen is lit and the proximity sensor is covered.
 * Then the bubble and the card ignore touches, so fabric can't start, stop or confirm anything.
 * The sensor is only on while the lock screen is lit, which is a few seconds at a time.
 */
class PocketGuard(private val ctx: Context) : SensorEventListener {
    private val main = Handler(Looper.getMainLooper())
    private val sensors = ctx.sys<SensorManager>()
    private val proximity: Sensor? = runCatching { sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY) }.getOrNull()
    private val watchers = CopyOnWriteArrayList<(Boolean) -> Unit>()
    private var listening = false

    /** The phone is covered while locked. */
    @Volatile var covered = false; private set

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = update()
    }

    fun start() {
        if (proximity == null) return
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
        runCatching { ctx.registerReceiver(screen, f) }
        update()
    }

    fun observe(w: (Boolean) -> Unit): () -> Unit { watchers += w; return { watchers -= w } }

    private fun update() {
        val lit = runCatching { ctx.sys<PowerManager>().isInteractive && ctx.sys<KeyguardManager>().isKeyguardLocked }.getOrDefault(false)
        sense(lit)
        // The keyguard can still be closing when USER_PRESENT arrives: look again shortly.
        main.postDelayed({ sense(runCatching { ctx.sys<PowerManager>().isInteractive && ctx.sys<KeyguardManager>().isKeyguardLocked }.getOrDefault(false)) }, 600)
    }

    private fun sense(on: Boolean) {
        val p = proximity ?: return
        if (on == listening) return
        listening = on
        if (on) runCatching { sensors.registerListener(this, p, SensorManager.SENSOR_DELAY_NORMAL, main) }
        else { runCatching { sensors.unregisterListener(this) }; set(false) }
    }

    private fun set(v: Boolean) {
        if (v == covered) return
        covered = v
        watchers.forEach { it(v) }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val range = proximity?.maximumRange ?: 5f
        set(e.values.firstOrNull()?.let { it < minOf(range, 5f) && it < range } ?: false)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
