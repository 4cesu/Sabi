package io.github.x4cesu.sabi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJobTest {
    @Test
    fun `an answer is read, also with chatter and bullets around it`() {
        val note = readAiNote("Sure!\n```json\n{\"title\":\" Groceries \",\"lines\":[\"- Gatas\",\"1. Itlog\",\"\",\"[ ] Kape\",\"2 kilo rice\\nAsin\"]}\n``` Enjoy")!!
        assertEquals("Groceries", note.title)
        assertEquals(listOf("Gatas", "Itlog", "Kape", "2 kilo rice", "Asin"), note.lines)
        assertEquals("", readAiNote("""{"lines":["a"],"title":null}""")!!.title)
    }

    @Test
    fun `anything else is not taken for an answer`() =
        listOf("", "Sorry", "}{", "{\"lines\":[]}", "{\"lines\":\"a\"}", "{\"title\":\"x\"}", "{\"lines\":[1,null,{}]}", "{broken}").forEach { assertNull(it, readAiNote(it)) }

    @Test
    fun `the wish is only sent when it was asked for`() {
        assertTrue("rhyme" in aiOrder(AiJob.OTHER, "make it rhyme"))
        assertTrue("rhyme" !in aiOrder(AiJob.SORT, "make it rhyme"))
    }
}
