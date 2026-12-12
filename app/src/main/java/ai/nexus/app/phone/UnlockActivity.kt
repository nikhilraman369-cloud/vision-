package ai.nexus.app.phone

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * An invisible screen that asks Android to take the lock screen away. With Smart Lock trusting your earbuds this is
 * instant; otherwise Android shows its own unlock prompt. Jarvis never sees or types your PIN.
 */
class UnlockActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { done(true); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = done(true)
            override fun onDismissCancelled() = done(false)
            override fun onDismissError() = done(false)
        })
    }

    private fun done(ok: Boolean) {
        result = ok
        latch?.countDown()
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        @Volatile private var latch: CountDownLatch? = null
        @Volatile private var result = false

        /** Blocks (worker thread) until the lock screen is gone or [waitMs] pass. */
        fun unlock(ctx: Context, waitMs: Long): Boolean {
            val km = ctx.getSystemService(KeyguardManager::class.java)
            if (!km.isKeyguardLocked) return true
            val l = CountDownLatch(1)
            latch = l
            result = false
            val started = runCatching {
                ctx.startActivity(Intent(ctx, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
            }.isSuccess
            if (!started) return false
            l.await(waitMs, TimeUnit.MILLISECONDS)
            latch = null
            return result || !km.isKeyguardLocked
        }
    }
}
