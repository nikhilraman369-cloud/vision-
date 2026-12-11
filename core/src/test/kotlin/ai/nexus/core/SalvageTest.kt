package ai.nexus.core

import ai.nexus.core.life.LifeStore
import ai.nexus.core.memory.LongTermMemory
import ai.nexus.core.memory.MemoryStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A damaged saved file must never load as empty and then be overwritten by the next save. */
class SalvageTest {
    private class Store(var content: String?) : MemoryStorage {
        val asides = mutableListOf<String>()
        override fun read() = content
        override fun write(data: String) { content = data }
        override fun keepAside(reason: String) { asides += content ?: "" }
    }

    private class Broken : MemoryStorage {
        var asides = 0
        override fun read(): String = throw java.io.IOException("keystore unavailable")
        override fun write(data: String) {}
        override fun keepAside(reason: String) { asides++ }
    }

    @Test fun oneBadMemoryIsDroppedTheRestKept() {
        val text = """{"enabled":true,"items":[
            {"kind":"FACT","value":"my bike is a Classic 350"},
            {"kind":"NO_SUCH_KIND","value":"from a future version"},
            {"kind":"CONTACT_ALIAS","key":"mom","value":"Sunita Sharma"}],
            "settings":{"name":"Nikhil","speechRate":"fast","language":"en"}}"""
        val store = Store(text)
        val m = LongTermMemory(store)
        assertEquals(listOf("my bike is a Classic 350", "Sunita Sharma"), m.items.map { it.value })
        assertEquals("Nikhil", m.settings.name, "a bad setting must not reset the others")
        assertEquals("en", m.settings.language)
        assertEquals(1.0f, m.settings.speechRate, "the bad setting falls back to its default")
        assertEquals(1, store.asides.size, "the original file is kept aside before anything overwrites it")
        assertTrue(store.asides[0].contains("NO_SUCH_KIND"))
        assertNotNull(m.loadProblem)
        assertTrue(m.loadProblem!!.contains("2 damaged"), m.loadProblem)
    }

    @Test fun healthyFileHasNoProblem() {
        val store = Store("""{"items":[{"kind":"FACT","value":"likes cricket"}]}""")
        val m = LongTermMemory(store)
        assertEquals(1, m.items.size)
        assertNull(m.loadProblem)
        assertTrue(store.asides.isEmpty())
    }

    @Test fun garbageStartsFreshButKeepsTheFile() {
        val store = Store("NXE1:%%%not json at all")
        val m = LongTermMemory(store)
        assertTrue(m.items.isEmpty())
        assertEquals(1, store.asides.size)
        assertNotNull(m.loadProblem)
    }

    @Test fun unreadableStorageIsKeptAside() {
        val s = Broken()
        val m = LongTermMemory(s)
        assertTrue(m.items.isEmpty())
        assertEquals(1, s.asides)
        assertTrue(m.loadProblem!!.contains("keystore unavailable"))
    }

    @Test fun lifeStoreRecoversTasksAndKeepsDefaultModes() {
        val text = """{"tasks":[{"title":"pay electricity bill"},{"title":123456,"done":"maybe"},{"title":"call the bank"}],
            "modes":[{"broken":true}],"lastBriefDay":"yesterday"}"""
        val store = Store(text)
        val life = LifeStore(store)
        assertEquals(listOf("pay electricity bill", "call the bank"), life.data.tasks.map { it.title })
        assertTrue(life.data.modes.isNotEmpty(), "a fully broken list falls back to its defaults")
        assertEquals(0, life.data.lastBriefDay)
        assertEquals(1, store.asides.size)
        assertNotNull(life.loadProblem)
    }
}
