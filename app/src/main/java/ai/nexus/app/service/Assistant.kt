package ai.nexus.app.service

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.ListenActivity
import ai.nexus.app.listen.Source

/**
 * Makes Jarvis choosable as the phone's digital assistant: then holding the power button starts it, over any app and on
 * the lock screen. Android reports only that the button was held, never that it was let go, so here a pause ends listening.
 */
class AssistantService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // Jarvis has its own eyes; Android need not hand over what is on screen.
        disabledShowContext = VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT
        JarvisApp.get(this).session.warm()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        startActivity(Intent(this, ListenActivity::class.java).setAction(ListenActivity.POWER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
}

class AssistantSessions : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistantSession(this)
}

/** Draws nothing: the bubble, the card and the glow are the interface. While it is open Android runs Jarvis like the app in front. */
private class AssistantSession(private val service: AssistantSessions) : VoiceInteractionSession(service) {
    private var stopWatching: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val session = JarvisApp.get(service).session
        // Without phone control there is no floating card: a screen shows it.
        if (JarvisAccessibility.instance == null) {
            runCatching { service.startActivity(Intent(service, ListenActivity::class.java).setAction(ListenActivity.POWER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            hide()
            return
        }
        session.toggle(Source.POWER)
        if (stopWatching != null) return
        var began = false
        stopWatching = session.observe { s -> if (s.listening) began = true else if (began && s.stage != ai.nexus.app.listen.Stage.WORKING) hide() }
    }

    override fun onHide() {
        stopWatching?.invoke(); stopWatching = null
        super.onHide()
    }
}

/** Android insists that an assistant names a speech recogniser of its own. Jarvis uses the phone's, so this one declines. */
class NoRecognition : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback?) { runCatching { callback?.error(SpeechRecognizer.ERROR_CLIENT) } }
    override fun onCancel(callback: Callback?) {}
    override fun onStopListening(callback: Callback?) {}
}
