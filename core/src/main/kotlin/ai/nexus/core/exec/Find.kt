package ai.nexus.core.exec

import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import ai.nexus.core.text.Fuzzy

/** Finding things on screen the way a person would: by what they say, where they are, and what they look like. */
object Find {
    fun norm(s: String?): String = s.orEmpty().lowercase()
        .replace('’', '\'').replace(Regex("""[^\p{L}\p{N}']+"""), " ").replace("'", "").trim()

    private fun words(s: String?) = norm(s).split(' ').filter { it.isNotEmpty() }

    /** The texts a node is known by, strongest first. */
    fun names(n: UiNode): List<String> = listOfNotNull(
        n.text?.takeIf { it.isNotBlank() && !(n.editable && it == n.hintText) },
        n.contentDescription?.takeIf { it.isNotBlank() },
        n.hintText?.takeIf { it.isNotBlank() },
    )

    /** How well [said] names [n], 0..1. */
    fun score(n: UiNode, said: String): Double {
        val sw = words(said)
        if (sw.isEmpty()) return 0.0
        var best = 0.0
        for (name in names(n)) best = maxOf(best, textScore(sw, name))
        n.shortViewId?.let { best = maxOf(best, 0.9 * textScore(sw, it.replace('_', ' '))) }
        return best
    }

    fun textScore(sw: List<String>, name: String): Double {
        val nw = words(name)
        if (nw.isEmpty()) return 0.0
        if (nw == sw) return 1.0
        if (nw.size > 12) return 0.0
        // "Settings, button" / "Like (1.2K)" / "Wi-Fi, On": said words first, then a little extra
        if (nw.size > sw.size && nw.subList(0, sw.size) == sw) return 0.93 - 0.02 * minOf(nw.size - sw.size, 6)
        val (saidShare, namedShare, q) = Fuzzy.cover(sw, nw)
        if (saidShare < 0.99) return 0.0
        return q * (0.62 + 0.3 * namedShare)
    }

    fun onScreen(s: ScreenSnapshot, n: UiNode): Boolean {
        val b = n.bounds
        return n.visible && b.width > 0 && b.height > 0 && b.right > 0 && b.bottom > 0 && b.left < s.screenWidth && b.top < s.screenHeight
    }

    /** The node a person means by [said], or null when nothing fits well enough. */
    fun best(s: ScreenSnapshot, said: String, min: Double = 0.75, accept: (UiNode) -> Boolean = { true }): UiNode? {
        var best: UiNode? = null
        var bestScore = 0.0
        for (n in s.nodes) {
            if (!onScreen(s, n) || !accept(n)) continue
            var sc = score(n, said)
            if (sc < min) continue
            val target = s.clickableTarget(n)
            if (target.clickable || n.editable || n.checkable) sc += 0.02
            if (n.password) sc -= 0.5
            if (sc > bestScore + 1e-9) { best = n; bestScore = sc }
        }
        return best
    }

    /** First of [labels] (in order of preference) that some node on screen is called, exactly or as "label, …". */
    fun byLabels(s: ScreenSnapshot, labels: List<String>, accept: (UiNode) -> Boolean = { true }): UiNode? {
        for (l in labels) {
            val lw = words(l)
            if (lw.isEmpty()) continue
            var hit: UiNode? = null
            var hitScore = 0.0
            for (n in s.nodes) {
                if (!onScreen(s, n) || !accept(n)) continue
                for (name in names(n)) {
                    val nw = words(name)
                    val sc = when {
                        nw == lw -> 1.0
                        nw.size > lw.size && nw.subList(0, lw.size) == lw && nw.size <= lw.size + 3 -> 0.9
                        else -> 0.0
                    }
                    if (sc > hitScore) { hit = n; hitScore = sc }
                }
            }
            if (hit != null) return hit
        }
        return null
    }

    fun byId(s: ScreenSnapshot, vararg ids: String): UiNode? {
        for (id in ids) s.nodes.firstOrNull { it.shortViewId == id && onScreen(s, it) }?.let { return it }
        return null
    }

    fun byIdPart(s: ScreenSnapshot, vararg parts: String): UiNode? {
        for (p in parts) s.nodes.firstOrNull { n -> n.shortViewId?.lowercase()?.contains(p) == true && onScreen(s, n) }?.let { return it }
        return null
    }

    /** What to press for [n]: itself if it takes clicks, else the nearest ancestor that does. */
    fun target(s: ScreenSnapshot, n: UiNode): UiNode = s.clickableTarget(n)

    /** The main scrolling list: the biggest scrollable thing on screen. */
    fun mainList(s: ScreenSnapshot): UiNode? = s.nodes
        .filter { it.scrollable && onScreen(s, it) && it.bounds.height > s.screenHeight / 8 }
        .maxByOrNull { it.bounds.area }

    private fun hasLabel(n: UiNode): Boolean = n.flatten().any { names(it).isNotEmpty() }

    /** The items of the main list in reading order: chats, songs, videos, results, settings rows. */
    fun items(s: ScreenSnapshot): List<UiNode> {
        val minH = s.screenHeight * 0.03
        fun visibleShare(n: UiNode): Double {
            val b = n.bounds
            val top = maxOf(b.top, 0); val bottom = minOf(b.bottom, s.screenHeight)
            return if (b.height <= 0) 0.0 else (bottom - top).toDouble() / b.height
        }
        var list = mainList(s)
        // Unwrap single-child wrappers (a list inside a frame inside the scroll view).
        var kids = list?.children?.filter { it.visible } ?: emptyList()
        while (list != null && kids.size == 1 && kids[0].children.size > 1) { list = kids[0]; kids = list.children.filter { it.visible } }
        val fromList = kids.filter { k ->
            k.bounds.height >= minH && k.bounds.width >= s.screenWidth * 0.2 && visibleShare(k) >= 0.5 && hasLabel(k) &&
                (k.clickable || k.flatten().any { it.clickable })
        }
        if (fromList.size >= 2) return order(fromList)
        // No usable list: big clickable things that don't contain each other.
        val big = s.nodes.filter { n -> n.clickable && onScreen(s, n) && n.bounds.height >= minH && n.bounds.width >= s.screenWidth * 0.25 && hasLabel(n) && visibleShare(n) >= 0.5 }
        val outer = big.filter { n -> big.none { o -> o !== n && o.bounds.contains(n.bounds) && o.bounds != n.bounds } }
        return order(outer.filter { it.bounds.height < s.screenHeight * 0.7 })
    }

    private fun order(ns: List<UiNode>): List<UiNode> {
        val rowH = 24
        return ns.sortedWith(compareBy({ it.bounds.top / rowH }, { it.bounds.left }))
    }

    /** What a tap on [n] should hit, for TAP_NTH: the item itself or its main clickable part. */
    fun itemTarget(n: UiNode): UiNode = if (n.clickable) n else n.flatten().filter { it.clickable }.maxByOrNull { it.bounds.area } ?: n

    /** Buttons worth numbering for "show numbers". */
    fun numberable(s: ScreenSnapshot): List<UiNode> {
        val c = s.nodes.filter { n -> (n.clickable || n.editable || n.checkable) && onScreen(s, n) && n.bounds.width >= 16 && n.bounds.height >= 16 && n.bounds.area < s.screenWidth.toLong() * s.screenHeight * 6 / 10 }
        // Drop a clickable that only wraps one other clickable of nearly the same size.
        val keep = c.filter { n -> c.none { o -> o !== n && n.bounds.contains(o.bounds) && o.bounds.area * 10 >= n.bounds.area * 9 && o.bounds != n.bounds } }
        return order(keep).take(99)
    }

    // ---------------------------------------------------------------- typing

    /** The text box to type into: the focused one, else the chat/search box at the bottom or top. */
    fun input(s: ScreenSnapshot): UiNode? {
        val fields = s.nodes.filter { it.editable && it.enabled && onScreen(s, it) }
        return fields.firstOrNull { it.focused } ?: fields.maxByOrNull { it.bounds.top }
    }

    private val searchWords = listOf("search", "find", "khojein", "search or type", "search youtube", "search spotify")

    fun isSearchBox(n: UiNode): Boolean = n.editable && (
        names(n).any { nm -> norm(nm).let { t -> searchWords.any { t.startsWith(it) || t.contains(" $it") } } } ||
            n.shortViewId?.lowercase()?.let { it.contains("search") || it.contains("query") } == true)

    fun searchBox(s: ScreenSnapshot): UiNode? =
        s.nodes.firstOrNull { it.focused && isSearchBox(it) && onScreen(s, it) } ?: s.nodes.firstOrNull { isSearchBox(it) && onScreen(s, it) }

    fun searchButton(s: ScreenSnapshot): UiNode? =
        byLabels(s, listOf("Search", "Search YouTube", "Search Spotify", "Search or type", "Find", "Search WhatsApp", "Search settings", "Search apps"), accept = { !it.editable })
            ?: byId(s, "menuitem_search", "menu_search", "action_search", "search_button", "search", "search_icon", "search_bar", "search_box", "search_edit_frame", "menu_item_search")
            ?: byIdPart(s, "search")

    private val sendLabels = listOf("Send", "Send message", "Send now", "Post", "Reply", "Bhejein", "Send SMS", "Send MMS", "Send prompt", "Submit")

    fun sendButton(s: ScreenSnapshot): UiNode? =
        byId(s, "send", "send_button", "send_btn", "row_thread_composer_button_send", "chat_send_button", "composer_send_button", "send_message_button", "sendButton")
            ?: byLabels(s, sendLabels, accept = { !it.editable })
            ?: byIdPart(s, "send")

    // ---------------------------------------------------------------- switches

    /** The on/off state a node (or the switch inside its row) shows, if it shows one. */
    fun stateOf(s: ScreenSnapshot, n: UiNode): Boolean? {
        val row = target(s, n)
        val nodes = (row.flatten() + n.flatten()).distinct()
        nodes.firstOrNull { it.checkable }?.let { return it.checked }
        for (x in nodes) parseState(x.state)?.let { return it }
        for (x in nodes) for (name in names(x)) parseState(name, loose = true)?.let { return it }
        if (row.selected || n.selected) return true
        return null
    }

    private val onWords = listOf("on", "enabled", "turned on", "active", "connected", "chalu", "is on")
    private val offWords = listOf("off", "disabled", "turned off", "inactive", "not connected", "disconnected", "unavailable", "is off")

    fun parseState(text: String?, loose: Boolean = false): Boolean? {
        val t = norm(text)
        if (t.isEmpty()) return null
        if (!loose) {
            if (offWords.any { t == it || t.startsWith("$it ") }) return false
            if (onWords.any { t == it || t.startsWith("$it ") }) return true
            return null
        }
        val w = t.split(' ')
        // "Wi-Fi, On" / "Bluetooth off" / "Mobile data, not connected": the state is at the end.
        val tail2 = w.takeLast(2).joinToString(" ")
        if (tail2 in offWords || w.last() in setOf("off", "disabled", "disconnected", "unavailable")) return false
        if (tail2 in onWords || w.last() in setOf("on", "enabled", "connected", "active")) return true
        return null
    }

    /** The switch for [labels] on a settings-like page, and whether it is on. */
    fun switchFor(s: ScreenSnapshot, labels: List<String>): UiNode? {
        val label = byLabels(s, labels) ?: return s.nodes.firstOrNull { it.checkable && onScreen(s, it) && it.bounds.top < s.screenHeight / 2 }
        val row = target(s, label)
        return row.flatten().firstOrNull { it.checkable } ?: s.nodes.firstOrNull { sw ->
            sw.checkable && onScreen(s, sw) && kotlin.math.abs(sw.bounds.centerY - label.bounds.centerY) < s.screenHeight / 30
        } ?: row
    }

    // ---------------------------------------------------------------- quick settings tiles

    /** A quick-settings tile called one of [names]; [avoid] keeps "Data saver" from passing for "Data". */
    fun tile(s: ScreenSnapshot, names: List<String>, avoid: List<String> = emptyList()): UiNode? {
        val avoidN = avoid.map { norm(it) }
        for (name in names) {
            val nw = words(name)
            val hit = s.nodes.firstOrNull { n ->
                onScreen(s, n) && names(n).any { lbl ->
                    val lw = words(lbl)
                    val t = norm(lbl)
                    lw.size >= nw.size && lw.subList(0, nw.size) == nw && avoidN.none { t.contains(it) } &&
                        (lw.size == nw.size || lw.size <= nw.size + 5)
                }
            }
            if (hit != null) return target(s, hit)
        }
        return null
    }

    // ---------------------------------------------------------------- safety

    private val moneyApps = setOf(
        "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "com.dreamplug.androidapp",
        "com.mobikwik_new", "com.freecharge.android", "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.sbi.upi", "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc", "com.hdfcbank.payzapp", "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "com.pnb.pnbone",
        "com.canarabank.mobility", "com.unionbank.ecommerce.mobile.android", "com.fss.indus", "com.idbibank.abhay_card", "com.yesbank",
        "com.zerodha.kite3", "com.nextbillion.groww", "in.upstox.pro", "com.angelbroking.angelapp", "com.myairtelapp", "com.amazon.mShop.android.pay",
        "com.whatsapp.payments", "com.jio.myjio", "com.bharatpe.app", "money.super.payments", "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge",
    )

    /** Banking, payments, trading and wallets: Jarvis never taps or types in these. */
    fun isMoneyApp(pkg: String?): Boolean {
        if (pkg == null) return false
        if (pkg in moneyApps) return true
        val parts = pkg.lowercase().split('.')
        return parts.any { p -> p.contains("bank") || p == "upi" || p.startsWith("paytm") || p.contains("phonepe") || p.contains("wallet") || p == "bhim" || p.contains("mobikwik") }
    }

    private val moneyLabels = listOf(
        "pay", "pay now", "payment", "make payment", "proceed to pay", "proceed to payment", "place order", "buy now", "checkout", "check out",
        "add money", "send money", "transfer", "confirm payment", "pay securely", "upi", "net banking", "card details", "cvv", "recharge now",
    )

    /** Buttons that spend money. */
    fun isMoneyButton(n: UiNode): Boolean = names(n).any { nm ->
        val t = norm(nm)
        moneyLabels.any { t == it || t.startsWith("$it ") } || Regex("""^pay [₹$]?\s?\d""").containsMatchIn(t) || t.startsWith("₹") && t.contains("pay")
    }
}
