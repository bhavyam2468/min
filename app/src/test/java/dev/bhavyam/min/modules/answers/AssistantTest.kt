package dev.bhavyam.min.modules.answers

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantTest {

    private fun payloads(vararg lines: String) = Assistant.payloads(lines.asSequence()).toList()

    @Test fun takesTheDataOfEachDataLine() {
        assertEquals(listOf("{\"a\":1}", "{\"b\":2}"), payloads("data: {\"a\":1}", "", "data:{\"b\":2}", "data: [DONE]"))
    }

    @Test fun ignoresCommentsEventNamesAndBlankLines() {
        assertEquals(listOf("x"), payloads(": keep-alive", "event: message", "", "id: 7", "data: x"))
    }

    @Test fun stopsAtDoneEvenIfMoreFollows() {
        assertEquals(listOf("one"), payloads("data: one", "data: [DONE]", "data: two"))
    }

    @Test fun aStreamThatNeverSaysDoneEndsWithTheConnection() {
        assertEquals(listOf("one", "two"), payloads("data: one", "data: two"))
    }

    @Test fun readsOnlyAsFarAsAskedFor() {
        var pulled = 0
        val lines = generateSequence { "data: chunk${pulled++}" }
        assertEquals(listOf("chunk0", "chunk1"), Assistant.payloads(lines).take(2).toList())
        assertEquals(2, pulled)
    }
}
