package ai.nexus.app.listen

import ai.nexus.app.sys
import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Bluetooth hands-free voice recognition: what earbuds expect after their "assistant" gesture.
 * Accepting it opens the earbuds' microphone and tells them an assistant is listening (no error beep).
 */
object HeadsetVr {
    @Volatile private var proxy: BluetoothHeadset? = null
    @Volatile private var asked = false

    /** Connects to the hands-free profile once Bluetooth permission is there. Safe to call often. */
    fun init(ctx: Context) {
        if (proxy != null || asked) return
        if (Build.VERSION.SDK_INT >= 31 && ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val adapter = runCatching { ctx.sys<BluetoothManager>().adapter }.getOrNull() ?: return
        asked = true
        runCatching {
            adapter.getProfileProxy(ctx.applicationContext, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, p: BluetoothProfile) { proxy = p as? BluetoothHeadset }
                override fun onServiceDisconnected(profile: Int) { proxy = null; asked = false }
            }, BluetoothProfile.HEADSET)
        }.onFailure { asked = false }
    }

    /** Starts voice recognition on the connected earbuds: the device, or null when it can't. */
    fun start(): BluetoothDevice? = runCatching {
        val h = proxy ?: return null
        @Suppress("MissingPermission")
        val d = h.connectedDevices.firstOrNull() ?: return null
        @Suppress("MissingPermission")
        if (h.startVoiceRecognition(d)) d else null
    }.getOrNull()

    fun stop(d: BluetoothDevice) {
        @Suppress("MissingPermission")
        runCatching { proxy?.stopVoiceRecognition(d) }
    }
}
