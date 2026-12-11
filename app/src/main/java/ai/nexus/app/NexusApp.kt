package ai.nexus.app

import kotlinx.coroutines.flow.first
import android.app.Application
import android.content.Context
import android.content.Intent
import ai.nexus.app.device.AndroidDevice
import ai.nexus.app.service.OverlayService
import ai.nexus.app.device.AndroidSystemActions
import ai.nexus.app.voice.VoiceEngine
import ai.nexus.core.agent.AgentState
import ai.nexus.core.agent.Nexus
import ai.nexus.core.agent.NexusEvent
import ai.nexus.core.agent.Outcome
import ai.nexus.core.llm.ClaudeBrain
import ai.nexus.core.memory.FileMemoryStorage
import ai.nexus.core.memory.LongTermMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

data class ChatLine(val fromUser: Boolean, val text: String, val detail: Boolean = false)

/** Owns the single NEXUS instance shared by the app screen, the bubble and voice. */
class NexusApp : Application() {
    /** Safety net: an error in any background job is logged and shown, never allowed to close the app. */
    private val guard = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        runCatching { File(filesDir, "crash.txt").appendText("${java.util.Date()} [coroutine] ${e.stackTraceToString().take(4000)}\n\n") }
        runCatching { android.os.Handler(android.os.Looper.getMainLooper()).post { add(ChatLine(false, "⚠ Something went wrong (${e.javaClass.simpleName}: ${e.message?.take(120)}). I logged it; carry on.", detail = true)) } }
    }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + guard)
    lateinit var memory: LongTermMemory
    lateinit var life: ai.nexus.core.life.LifeEngine
    lateinit var memoryFile: ai.nexus.app.util.EncryptedStorage
    lateinit var lifeFile: ai.nexus.app.util.EncryptedStorage
    lateinit var systemActions: AndroidSystemActions
    lateinit var voicePacks: ai.nexus.app.voice.VoicePackManager
    lateinit var cinematic: ai.nexus.app.voice.CinematicVoice
    val sounds = ai.nexus.app.voice.SoundFx()

    private val _stuck = MutableStateFlow<NexusEvent.Stuck?>(null)
    /** Set while NEXUS is waiting to be taught; the bubble shows the stuck card. */
    val stuck: StateFlow<NexusEvent.Stuck?> = _stuck
    private val _mode = MutableStateFlow<String?>(null)
    val mode: StateFlow<String?> = _mode
    lateinit var nexus: Nexus
    lateinit var jarvisBrain: ai.nexus.app.brain.JarvisBrain
    lateinit var voice: VoiceEngine
    lateinit var device: AndroidDevice
    lateinit var haptics: ai.nexus.app.voice.HapticEngine
    lateinit var edgeGlow: ai.nexus.app.ui.EdgeGlow

    private val _teaching = MutableStateFlow(false)
    val teaching: StateFlow<Boolean> = _teaching

    private val _chat = MutableStateFlow<List<ChatLine>>(emptyList())
    val chat: StateFlow<List<ChatLine>> = _chat
    private val _status = MutableStateFlow("Ready")
    val status: StateFlow<String> = _status

    override fun onCreate() {
        super.onCreate()
        // Everything is stored encrypted on the phone (AES-GCM, key in the Android Keystore).
        memoryFile = ai.nexus.app.util.EncryptedStorage(File(filesDir, "nexus-memory.json"))
        lifeFile = ai.nexus.app.util.EncryptedStorage(File(filesDir, "nexus-life.json"))
        memory = LongTermMemory(memoryFile)
        life = ai.nexus.core.life.LifeEngine(ai.nexus.core.life.LifeStore(lifeFile), memory)
        installCrashLog()
        device = AndroidDevice(this)
        systemActions = AndroidSystemActions(this)
        nexus = Nexus(device, systemActions, memory, brain = buildBrain(), scope = scope, life = life)
        // Ears: the phone's recogniser hears one command per wake; a repeated "Hey Jarvis" is dropped from what it heard.
        voice = VoiceEngine(this, chooseBest = { options -> bestGuess(options.map(::stripWake)) }) { text -> onHeard(text) }
        voice.init()
        voice.agentBusy = { nexus.state.value == AgentState.THINKING || nexus.state.value == AgentState.EXECUTING }
        voice.agentWaiting = { nexus.state.value == AgentState.WAITING_FOR_USER }
        migrateTo21()
        migrateTo23()
        migrateTo413()
        migrateTo50()
        applySettings()

        // Real answers without any key: Wikipedia, weather, dictionary, news.
        val free = ai.nexus.app.brain.FreeKnowledge(this, systemActions)
        nexus.knowledge = { q -> free.answer(q) }
        // Jarvis's own brain on the phone (free, offline): loads in the background if downloaded.
        jarvisBrain = ai.nexus.app.brain.JarvisBrain(this, scope) { b -> nexus.phoneBrain = b }
        jarvisBrain.start(memory.settings.usePhoneBrain)
        watchPressure()
        haptics = ai.nexus.app.voice.HapticEngine(this)
        edgeGlow = ai.nexus.app.ui.EdgeGlow(this)
        watchGlow()
        nexus.selfPackage = packageName
        _mode.value = life.data.activeMode
        voicePacks = ai.nexus.app.voice.VoicePackManager(this, scope)
        cinematic = ai.nexus.app.voice.CinematicVoice(this, voicePacks)
        voice.cinematic = cinematic
        voice.onNeuralBroken = { reloadVoiceSoon() }
        // Old voice downloads nothing uses any more (the built-in voice replaced them): free the space.
        scope.launch(Dispatchers.IO) { runCatching { voicePacks.deleteLeftovers() } }
        nexus.waitForSpeech = {
            kotlinx.coroutines.withTimeoutOrNull(4000) { voice.state.first { it == ai.nexus.app.voice.VoiceState.SPEAKING } }
            kotlinx.coroutines.withTimeoutOrNull(180_000) { voice.state.first { it != ai.nexus.app.voice.VoiceState.SPEAKING } }
        }
        watchEarbuds()
        powers = ai.nexus.app.life.PowersRuntime(this)
        powers.start()
        loadVoice()
        life.store.cleanup()
        // A saved file that couldn't be read in full was recovered (or kept aside): say so once, plainly.
        listOfNotNull(memory.loadProblem, life.store.loadProblem).forEach { add(ChatLine(false, "⚠ $it", detail = true)) }
        scope.launch { refreshVocabulary() }
        nexus.onSchedule = { a -> runCatching { ai.nexus.app.life.ReminderScheduler.scheduleAction(this@NexusApp, a) } }
        nexus.onUnschedule = { id -> runCatching { ai.nexus.app.life.ReminderScheduler.cancelAction(this@NexusApp, id) } }
        runCatching { ai.nexus.app.life.ReminderScheduler.scheduleAll(this@NexusApp) }

        // If listening fails (no recogniser, no internet, microphone busy), say why in the chat instead of staying silent.
        scope.launch {
            var lastShown: String? = null
            voice.hearingIssue.collect { why ->
                if (why != null && why != lastShown) {
                    lastShown = why
                    add(ChatLine(false, "⚠ I couldn't listen: $why.", detail = true))
                    if (::haptics.isInitialized) haptics.error()
                } else if (why == null) lastShown = null
            }
        }

        // If speaking ever fails, say so in the chat (once per reason) instead of staying silent.
        scope.launch {
            var lastShown: String? = null
            voice.issue.collect { why ->
                if (why != null && why != lastShown) {
                    lastShown = why
                    add(ChatLine(false, "⚠ I couldn't speak out loud: $why." + (voice.bluetoothHint()?.let { " $it" } ?: "") + " Open Panel → Voice → Test voice to check.", detail = true))
                } else if (why == null) lastShown = null
            }
        }

        scope.launch {
            nexus.events.collect { e ->
                when (e) {
                    is NexusEvent.Reply -> {
                        val last = _chat.value.lastOrNull()
                        if (e.continued && last != null && !last.fromUser) _chat.value = _chat.value.dropLast(1) + last.copy(text = last.text + " " + e.text)
                        else add(ChatLine(false, e.text))
                        if (e.speak) voice.speak(e.text)
                    }
                    is NexusEvent.StepStarted -> _status.value = if (e.total > 1) "Step ${e.index}/${e.total}: ${e.description}" else e.description
                    is NexusEvent.StepFinished -> if (e.outcome !is Outcome.Success) {
                        add(ChatLine(false, "• ${e.description}: ${e.outcome.message}", detail = true))
                        if (e.outcome is Outcome.Failed) haptics.error()
                        // Keep what the screen looked like when something went wrong, for "Copy screen info".
                        runCatching { device.snapshot() }.getOrNull()?.takeIf { it.packageName != packageName }?.let { lastAppScreen = it.toPromptText(150) }
                    }
                    is NexusEvent.StateChanged -> _status.value = when (e.state.also { if (it == AgentState.THINKING && memory.settings.earcons) sounds.thinking() }.also { if (it == AgentState.IDLE) scope.launch { kotlinx.coroutines.delay(700); if (nexus.state.value == AgentState.IDLE) voice.commandFinished() } }) {
                        AgentState.IDLE -> "Ready"
                        AgentState.THINKING -> "Thinking…"
                        AgentState.EXECUTING -> "Working…"
                        AgentState.PAUSED -> "Paused"
                        AgentState.WAITING_FOR_USER -> "Waiting for you"
                    }
                    is NexusEvent.Error -> { add(ChatLine(false, "⚠ ${e.message}", detail = true)); voice.commandFinished() }
                    is NexusEvent.Ack -> { if (e.text.isNotBlank()) add(ChatLine(false, e.text)); haptics.success(); if (memory.settings.earcons) sounds.success(); voice.tick() }
                    NexusEvent.HideBubble -> OverlayService.stop(this@NexusApp)
                    is NexusEvent.TeachingChanged -> { _teaching.value = e.active; if (!e.active) _stuck.value = null; teachNotification(e.active) }
                    is NexusEvent.Stuck -> { _stuck.value = e; haptics.error(); if (memory.settings.earcons) sounds.error() }
                    is NexusEvent.ModeChanged -> _mode.value = e.mode
                    is NexusEvent.VoiceMuted -> { voice.muted = e.muted; if (e.muted) voice.shutUp() }
                }
            }
        }
    }

    /** Element list of the last non-NEXUS screen, for "Copy screen info". */
    @Volatile var lastAppScreen: String? = null

    /**
     * The speech engine gives several guesses for what you said. Take the first
     * one NEXUS fully understands, instead of blindly trusting guess number one.
     */
    private fun bestGuess(options: List<String>): String {
        val opts = options.map { it.trim() }.filter { it.isNotEmpty() }
        if (opts.isEmpty()) return ""
        fun understood(t: String) = runCatching { nexus.parser.parse(t).steps }.getOrDefault(emptyList()).let { st ->
            st.isNotEmpty() && st.none { it.command is ai.nexus.core.nlu.Command.Agentic || it.command is ai.nexus.core.nlu.Command.Chat }
        }
        return opts.firstOrNull(::understood) ?: opts.first()
    }

    /** "Hey Jarvis, open YouTube" → "open YouTube" (the recogniser sometimes hears the wake word again). */
    private fun stripWake(t: String) = t.replace(WAKE_PREFIX, "").trim()

    // ---------------------------------------------------------------- memory and heat
    // The brain holds about 1.5 GB of RAM and works the GPU hard. When the phone runs short of memory, Android
    // closes whole apps, ears included; when it's hot, the brain makes it hotter. So the brain rests at those
    // times (commands keep working without it) and comes back on the next wake once things are fine.

    private fun availMemBytes(): Pair<Long, Boolean> = runCatching {
        val mi = android.app.ActivityManager.MemoryInfo()
        getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(mi)
        mi.availMem to mi.lowMemory
    }.getOrDefault(Long.MAX_VALUE to false)

    private fun thermal(): Int = if (android.os.Build.VERSION.SDK_INT >= 29)
        runCatching { getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus ?: 0 }.getOrDefault(0) else 0

    private fun watchPressure() {
        if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
            getSystemService(android.os.PowerManager::class.java)?.addThermalStatusListener(mainExecutor) { st ->
                if (st >= android.os.PowerManager.THERMAL_STATUS_SEVERE) jarvisBrain.rest("the phone is hot")
            }
        }
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(90_000)
                checkMemory()
            }
        }
    }

    private fun checkMemory() {
        val (avail, low) = availMemBytes()
        if ((low || avail < 450_000_000L) && jarvisBrain.loaded && nexus.state.value != AgentState.THINKING) jarvisBrain.rest("the phone was short of memory")
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            if (::cinematic.isInitialized) runCatching { cinematic.trim() }
            if (::jarvisBrain.isInitialized) checkMemory()
        }
    }

    /** On every wake: bring a resting brain back if memory and heat allow (with some headroom, so it doesn't flap). */
    fun wakeBrain() {
        if (!::jarvisBrain.isInitialized || !memory.settings.usePhoneBrain || jarvisBrain.loaded) return
        if (jarvisBrain.state.value !is ai.nexus.app.brain.JarvisBrain.State.Resting) return
        val (avail, low) = availMemBytes()
        if (low || avail < 800_000_000L || thermal() >= android.os.PowerManager.THERMAL_STATUS_SEVERE) return
        jarvisBrain.start(true)
    }

    /** The recogniser heard your command: show it on the glowing edge, wake the screen if the command needs it, do it. */
    private fun onHeard(text: String) {
        ai.nexus.app.voice.NexusVoiceService.showHeard(text)
        ai.nexus.app.voice.ScreenWakeController.prepareFor(this, this, text) { ask(text) }
    }

    /**
     * Wake Jarvis: "Hey Jarvis", a double-tap on the back, the bubble, the quick tile, the notification's Talk button.
     * It listens for ONE command, does it, and goes back to sleep. Nothing happens if it's already listening.
     */
    fun wake() {
        if (voice.listening) return
        wakeBrain()
        if (::haptics.isInitialized) haptics.tick()
        if (memory.settings.earcons) sounds.activate()
        voice.startListening()
    }

    /** The core / mic button: listen for one command (tap again to stop). */
    fun talk() {
        if (voice.listening) { voice.stopListening(); return }
        wake()
    }

    /** Quick-settings tile / any external trigger: start listening from anywhere. */
    fun quickListen() = wake()

    /** Kept for older callers: same as waking Jarvis (one command, then sleep). */
    fun startConversation() = wake()

    /** "Note" chip: whatever you say next is captured to the inbox. */
    @Volatile var pendingPrefix: String? = null
    fun talkWithPrefix(prefix: String) { pendingPrefix = prefix; talk() }

    fun rebuildBrain() { nexus.brain = buildBrain() }

    fun notifyHandsFreeError(message: String) { add(ChatLine(false, "⚠ $message", detail = true)); haptics.error() }

    /** Start "Hey Nexus" if the user turned it on (must be called while the app is in front). */
    fun ensureHandsFree(context: android.content.Context) {
        // "Hey Jarvis": on unless you turned it off (needs the microphone permission).
        val want = getSharedPreferences("nexus", MODE_PRIVATE).getBoolean("jarvis_on", true) &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (want && ai.nexus.app.voice.NexusVoiceService.instance == null) ai.nexus.app.voice.NexusVoiceService.start(context)
        if (!want && ai.nexus.app.voice.NexusVoiceService.instance != null) ai.nexus.app.voice.NexusVoiceService.stop(context)
    }

    /** Speak something NEXUS starts on its own (reminders, briefs, insights). */
    fun speakProactive(text: String) {
        add(ChatLine(false, text))
        if (memory.settings.speakResponses && !memory.settings.voiceMuted) voice.speak(text)
    }

    fun clearStuck() { _stuck.value = null }

    /** "Done" while teaching: save now if it has a name, else ask for one. */
    fun finishTeachingUi(ctx: Context) {
        if (nexus.teachingName != null) nexus.finishTeaching()
        else ctx.startActivity(Intent(ctx, ai.nexus.app.ui.TeachActivity::class.java).putExtra("finish", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    /** An ongoing notification with Done / Cancel while teaching: works even if the bubble isn't shown. */
    private fun teachNotification(active: Boolean) {
        val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
        if (!active) { nm.cancel(TEACH_NOTIF); return }
        nm.createNotificationChannel(android.app.NotificationChannel("nexus_teach", "Jarvis teaching", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val done = android.app.PendingIntent.getActivity(this, 31, Intent(this, ai.nexus.app.ui.TeachActivity::class.java).putExtra("finish", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val cancel = android.app.PendingIntent.getBroadcast(this, 32, Intent(this, ai.nexus.app.life.LifeReceiver::class.java).setAction(ai.nexus.app.life.LifeReceiver.ACTION_TEACH_CANCEL),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(TEACH_NOTIF, android.app.Notification.Builder(this, "nexus_teach").setSmallIcon(ai.nexus.app.R.drawable.ic_stat_jarvis)
            .setContentTitle("● Jarvis is watching").setContentText("Do the task yourself, then tap Done.")
            .addAction(android.app.Notification.Action.Builder(null, "Done ✓", done).build())
            .addAction(android.app.Notification.Action.Builder(null, "Cancel", cancel).build())
            .setOngoing(true).build())
    }

    /** A scheduled action is due. Behind a PIN lock it waits for you to unlock (via a notification). */
    fun runScheduledAction(id: String, force: Boolean = false) {
        val a = life.data.scheduled.firstOrNull { it.id == id && !it.done } ?: return
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!force && km?.isKeyguardLocked == true && km.isKeyguardSecure && ai.nexus.app.voice.ScreenWakeController.needsScreen(this, a.text)) {
            ai.nexus.app.life.ReminderScheduler.notifyRunWhenUnlocked(this, id, a.text); return
        }
        getSystemService(android.app.NotificationManager::class.java)?.cancel(id.hashCode())
        add(ChatLine(false, "⏰ Scheduled: ${a.text}", detail = true))
        ai.nexus.app.voice.ScreenWakeController.prepareFor(this, this, a.text) { nexus.runScheduled(id) }
    }

    /** Load the chosen neural voice pack if it's downloaded. */
    private val _voiceStatus = MutableStateFlow("")
    /** One line about the butler voice: not downloaded / loading / ready / why it failed. */
    val voiceStatus: StateFlow<String> = _voiceStatus

    /**
     * Load Jarvis's voice. The built-in voice always works; the optional Natural/Emma voice falls back to it if
     * it isn't downloaded or can't start. A build without the built-in voice downloads it once (any network:
     * it's the main voice), with the phone's voice covering meanwhile. [onResult] gets true when it's ready.
     */
    fun loadVoice(onResult: (Boolean) -> Unit = {}) {
        val s = memory.settings
        val packs = ai.nexus.app.voice.VoicePackManager
        voice.useNeural = s.voiceEngine != "system"
        if (s.voiceEngine == "system") { _voiceStatus.value = "Using the phone's own voice."; onResult(false); return }
        var id = s.voicePack.takeIf { voicePacks.pack(it) != null } ?: packs.JARVIS
        if (!voicePacks.available(id)) id = packs.JARVIS
        if (id == packs.JARVIS && !voicePacks.available(packs.JARVIS)) {
            _voiceStatus.value = "Getting Jarvis's voice (64 MB, one time)… the phone's voice speaks until it's ready."
            voice.useNeural = false
            if (!voicePacks.busy()) voicePacks.download(packs.JARVIS, wifiOnly = false) { loadVoice() }
            onResult(false); return
        }
        val title = voicePacks.pack(id)?.title ?: id
        _voiceStatus.value = "Loading $title…"
        cinematic.load(id) { ok ->
            if (!ok && id != packs.JARVIS && voicePacks.available(packs.JARVIS)) {
                val why = cinematic.lastError ?: "unknown reason"
                cinematic.load(packs.JARVIS) { ok2 ->
                    voice.useNeural = ok2
                    _voiceStatus.value = if (ok2) "⚠ $title couldn't start ($why), so Jarvis's built-in voice is speaking." else "⚠ Jarvis's voice couldn't start: ${cinematic.lastError ?: why}. The phone's voice is covering."
                    onResult(ok2)
                }
                return@load
            }
            voice.useNeural = ok
            _voiceStatus.value = if (ok) "✅ $title is speaking" + (if (id != packs.JARVIS) "" else " (built in)") else "⚠ Jarvis's voice couldn't start: ${cinematic.lastError ?: "unknown reason"}. The phone's voice is covering for now."
            onResult(ok)
        }
    }

    private var lastVoiceReload = 0L

    /** Jarvis's voice failed while speaking: rebuild it from scratch (at most every 30 s). */
    private fun reloadVoiceSoon() {
        val now = System.currentTimeMillis()
        if (now - lastVoiceReload < 30_000) return
        lastVoiceReload = now
        val id = cinematic.loadedPack ?: memory.settings.voicePack
        scope.launch(Dispatchers.Main) {
            kotlinx.coroutines.delay(1500)
            cinematic.load(id, force = true) { ok -> if (!ok) loadVoice() }
        }
    }

    /** Contacts, apps and remembered people feed the speech corrector, and tell the recogniser which names to expect. */
    suspend fun refreshVocabulary() {
        val contacts = runCatching { systemActions.allContactNames() }.getOrDefault(emptyList())
        val apps = runCatching { nexus.apps.allLabels() }.getOrDefault(emptyList())
        nexus.refreshVocabulary(contacts + apps, contacts)
        voice.biasWords = (contacts.take(80) + apps.take(40)).filter { it.length in 2..40 }.distinct()
    }

    /** JSON from the configured LLM (Claude), or null when the provider is local/off. */
    suspend fun llmJson(prompt: String): org.json.JSONObject? {
        val b = nexus.brain as? ClaudeBrain ?: return null
        if (memory.settings.llmProvider != "claude") return null
        val out = runCatching { b.complete("Return only valid JSON.", prompt, 800) }.getOrNull() ?: return null
        return runCatching { org.json.JSONObject(out.substring(out.indexOf('{'), out.lastIndexOf('}') + 1)) }.getOrNull()
    }

    suspend fun llmText(prompt: String): String? {
        val b = nexus.brain as? ClaudeBrain ?: return null
        if (memory.settings.llmProvider != "claude") return null
        return runCatching { b.complete("You are Jarvis, a concise writing assistant.", prompt, 1200) }.getOrNull()
    }

    /** Crashes are written to the diagnostics log, so they can be reviewed in the app. */
    private fun installCrashLog() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { File(filesDir, "crash.txt").appendText("${java.util.Date()} [${t.name}] ${e.stackTraceToString().take(4000)}\n\n") }
            prev?.uncaughtException(t, e)
        }
    }

    fun ask(text: String) {
        val n = ai.nexus.core.nlu.Fuzzy.normalize(text)
        // An SOS countdown is running: "cancel" / "stop" / "no" ends it, nothing else.
        if (powersReady() && powers.sosPending && n in setOf("cancel", "stop", "no", "cancel sos", "stop sos", "i m fine", "im fine", "i am fine", "ruko", "band karo")) { add(ChatLine(true, text)); powers.cancelSos(); return }
        if (n in setOf("that s all", "thats all", "that is all", "bas", "bas itna hi", "thank you that s all", "ok that s all", "goodbye", "bye")) {
            voice.endConversation(); add(ChatLine(true, text)); speakProactive("Anytime, ${memory.settings.addressAs}."); return
        }
        pendingPrefix?.let { p -> pendingPrefix = null; if (!text.startsWith(p, true)) { ask(p + text); return } }
        if (!text.equals("watch me", true)) scope.launch {
            runCatching { device.snapshot() }.getOrNull()?.takeIf { it.packageName != packageName }?.let { lastAppScreen = it.toPromptText(150) }
        }
        add(ChatLine(true, text))
        nexus.submit(text)
    }

    private fun add(line: ChatLine) { _chat.value = (_chat.value + line).takeLast(200) }

    fun clearChat() { _chat.value = emptyList() }

    // ------------------------------------------------------------ settings

    private val secrets get() = getSharedPreferences("nexus_secrets", Context.MODE_PRIVATE)

    var apiKey: String?
        get() = secrets.getString("anthropic_api_key", null)?.takeIf { it.isNotBlank() }
        set(v) { secrets.edit().putString("anthropic_api_key", v?.trim()).apply(); nexus.brain = buildBrain() }

    var model: String
        get() = secrets.getString("model", ClaudeBrain.DEFAULT_MODEL) ?: ClaudeBrain.DEFAULT_MODEL
        set(v) { secrets.edit().putString("model", v.trim()).apply(); nexus.brain = buildBrain() }

    private fun buildBrain() = apiKey?.takeIf { memory.settings.llmProvider == "claude" }?.let { runCatching { ClaudeBrain(it, model) }.getOrNull() }

    /** 2.1: simpler listening. Turn off the old always-on modes once. */
    private fun migrateTo21() {
        val prefs = getSharedPreferences("nexus", MODE_PRIVATE)
        if (prefs.getBoolean("migrated21", false)) return
        memory.updateSettings { it.copy(handsFree = false, continuousListening = false, wakeWordEnabled = false, followUpSeconds = 6,
            speakResponses = true, accurateListening = true, usePhoneBrain = true, volumeKeys = true) }
        prefs.edit().putBoolean("migrated21", true).apply()
    }

    /** 4.1.3: "just do it": no spoken "Done"/"Opened YouTube" (a vibration instead); answers are still spoken. */
    private fun migrateTo413() {
        val prefs = getSharedPreferences("nexus", MODE_PRIVATE)
        if (prefs.getBoolean("migrated413", false)) return
        memory.updateSettings { it.copy(spokenAcks = false) }
        prefs.edit().putBoolean("migrated413", true).apply()
    }

    /** 5.0: everyone gets Jarvis's own voice (built in); the old voice packs are gone. */
    private fun migrateTo50() {
        val prefs = getSharedPreferences("nexus", MODE_PRIVATE)
        if (prefs.getBoolean("migrated50", false)) return
        val ids = ai.nexus.app.voice.VoicePackManager.PACKS.map { it.id }
        memory.updateSettings { it.copy(voiceEngine = "neural", voicePack = if (it.voicePack in ids) it.voicePack else ai.nexus.app.voice.VoicePackManager.JARVIS) }
        prefs.edit().putBoolean("migrated50", true).apply()
    }

    /** 2.3: NEXUS talks through every task ("On it" → result). Make sure speech is on and never "quiet". */
    private fun migrateTo23() {
        val prefs = getSharedPreferences("nexus", MODE_PRIVATE)
        if (prefs.getBoolean("migrated23", false)) return
        memory.updateSettings { it.copy(quietAcks = false, spokenAcks = true, speakResponses = true, voiceMuted = false) }
        prefs.edit().putBoolean("migrated23", true).apply()
    }

    // ------------------------------------------------------------ calls announced, earbuds briefing (2.14)

    private fun prefs() = getSharedPreferences("nexus", MODE_PRIVATE)
    private val headsetTypes = setOf(
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* TYPE_BLE_HEADSET */,
    )

    fun headsetConnected(): Boolean = runCatching {
        getSystemService(android.media.AudioManager::class.java)!!.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type in headsetTypes }
    }.getOrDefault(false)

    /** "Rahul calling." in your earbuds. Only with earbuds/headphones in, so it never speaks out loud in a room. */
    fun announceCall(name: String, whatsapp: Boolean, video: Boolean) {
        if (powersReady()) powers.feel(name)
        if (!prefs().getBoolean("announce_calls", true) || memory.settings.voiceMuted || !headsetConnected()) return
        voice.speak(ai.nexus.core.life.Everyday.callerAnnouncement(name, whatsapp, video) + " Say answer or decline.")
    }

    /** NEXUS 3 superpowers (Rewind, Feel who it is, Doomscroll Breaker, Next Move, SOS shake). */
    lateinit var powers: ai.nexus.app.life.PowersRuntime
    fun powersReady() = ::powers.isInitialized

    @Volatile private var lastBriefing = 0L
    @Volatile private var lastHeadset = 0L

    /** When earbuds connect: a one-line briefing (time, next event, missed calls, low battery). At most every 3 hours, 6 AM–11 PM. */
    private fun watchEarbuds() {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return
        var initial = true
        am.registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
                if (initial) { initial = false; return }   // the first call lists what was already connected
                if (added.none { it.isSink && it.type in headsetTypes }) return
                val now = System.currentTimeMillis()
                if (now - lastHeadset < 20_000) return      // A2DP and SCO arrive together
                lastHeadset = now
                if (!prefs().getBoolean("earbuds_briefing", true) || memory.settings.voiceMuted) return
                val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                if (h < 6 || h >= 23 || now - lastBriefing < 3 * 3600_000L) return
                lastBriefing = now
                scope.launch {
                    kotlinx.coroutines.delay(2500)   // let the earbuds finish connecting
                    voice.speak(runCatching { nexus.briefingText() }.getOrNull() ?: return@launch)
                }
            }
        }, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    /** The edge glow follows Jarvis: cyan listening, violet thinking, amber speaking; gone when idle. */
    private fun watchGlow() {
        scope.launch(Dispatchers.Main) {
            kotlinx.coroutines.flow.combine(ai.nexus.app.voice.NexusVoiceService.ui, voice.state, nexus.state) { e, v, s -> Triple(e, v, s) }.collect { (e, v, s) ->
                val m = when {
                    v == ai.nexus.app.voice.VoiceState.LISTENING || v == ai.nexus.app.voice.VoiceState.HEARING -> ai.nexus.app.ui.EdgeGlow.Mode.LISTENING
                    v == ai.nexus.app.voice.VoiceState.SPEAKING -> ai.nexus.app.ui.EdgeGlow.Mode.SPEAKING
                    e.phase == ai.nexus.app.voice.NexusVoiceService.Phase.THINKING || s == AgentState.THINKING || s == AgentState.EXECUTING -> ai.nexus.app.ui.EdgeGlow.Mode.THINKING
                    else -> ai.nexus.app.ui.EdgeGlow.Mode.OFF
                }
                if (getSharedPreferences("nexus", MODE_PRIVATE).getBoolean("edge_glow", true)) edgeGlow.show(m, e.text.takeIf { m != ai.nexus.app.ui.EdgeGlow.Mode.LISTENING } ?: voice.partial.value)
            }
        }
        scope.launch(Dispatchers.Main) { ai.nexus.app.voice.NexusVoiceService.level.collect { if (!voice.listening) edgeGlow.level(it) } }
        scope.launch(Dispatchers.Main) { voice.level.collect { if (voice.listening) edgeGlow.level(it) } }
        scope.launch(Dispatchers.Main) { voice.partial.collect { p -> if (p.isNotBlank()) edgeGlow.show(ai.nexus.app.ui.EdgeGlow.Mode.LISTENING, p) } }
    }

    fun applySettings() {
        val s = memory.settings
        voice.language = s.language
        voice.speechRate = s.speechRate
        // Jarvis's voice is shaped by JarvisFx; this pitch only applies to the phone's voice when it has to cover.
        voice.pitch = 1f
        voice.effects = false
        voice.muted = s.voiceMuted
    }

    fun onAccessibilityConnected() { scope.launch { nexus.apps.refresh() } }

    companion object {
        private const val TEACH_NOTIF = 4242
        private val WAKE_PREFIX = Regex("^\\s*(?:(?:hey|hi|ok|okay|hello)\\s+(?:jarvis|jarvi|javis|jervis|service|travis)|jarvis|jervis|javis)\\b[\\s,.!]*", RegexOption.IGNORE_CASE)
        fun get(c: Context) = c.applicationContext as NexusApp
    }
}
