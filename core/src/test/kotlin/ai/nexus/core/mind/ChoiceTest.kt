package ai.nexus.core.mind

import kotlin.test.Test
import kotlin.test.assertEquals

class ChoiceTest {
    private val people = listOf("Rahul Sharma", "Rahul Verma", "Rahul Office")

    private fun pick(said: String, want: Int?, options: List<String> = people) = assertEquals(want, Choice.of(said, options), said)

    @Test fun byName() {
        pick("sharma", 0); pick("Rahul Verma", 1); pick("the office one", 2); pick("varma", 1); pick("send it to Rahul Sharma please", 0)
    }

    @Test fun byPlace() {
        pick("the first one", 0); pick("second", 1); pick("number 3", 2); pick("the last one", 2); pick("doosra wala", 1); pick("one", 0); pick("the third one", 2)
    }

    @Test fun noneOrUnclear() {
        pick("none of them", Choice.NONE); pick("cancel", Choice.NONE); pick("rahul", null); pick("um", null); pick("", null); pick("the fifth one", null)
    }

    @Test fun apps() { pick("youtube music", 1, listOf("YouTube", "YouTube Music")); pick("whatsapp business", 1, listOf("WhatsApp", "WhatsApp Business")) }
}
