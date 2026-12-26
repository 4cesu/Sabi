package io.github.x4cesu.sabi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TidyTest {
    /** What is said, then what should come out. */
    private val sentences = """
        bili ng gatas tapos bayad ng kuryente saka tawagan si Mama > Bili ng gatas | Bayad ng kuryente | Tawagan si Mama
        buy milk then pay the bills > Buy milk | Pay the bills
        buy milk and then pay the bills > Buy milk | Pay the bills
        milk, eggs, and bread > Milk | Eggs | Bread
        gatas, itlog, at tinapay > Gatas | Itlog | Tinapay
        gatas at itlog > Gatas at itlog
        bread and butter > Bread and butter
        meeting at 3 pm > Meeting at 3 pm
        call Ana, at 5 pm pick up the kids > Call Ana | At 5 pm pick up the kids
        dinner, at the office print the form > Dinner | At the office print the form
        um buy rice > Buy rice
        uhm, buy rice > Buy rice
        ano, bumili ng bigas > Bumili ng bigas
        ano bumili ng bigas > Bumili ng bigas
        ano ang dadalhin bukas > Ano ang dadalhin bukas
        ano ba ang oras ng klase > Ano ba ang oras ng klase
        ano yung sabi ni Ma'am > Ano yung sabi ni Ma'am
        tanungin kung ano ang oras > Tanungin kung ano ang oras
        tapos na ang report > Tapos na ang report
        i-check kung tapos na si Ben > I-check kung tapos na si Ben
        saka na ang bayad > Saka na ang bayad
        laba ng uniform at saka plantsa > Laba ng uniform | Plantsa
        laba ng uniform tsaka plantsa > Laba ng uniform | Plantsa
        laba tapos plantsa tapos tulog > Laba | Plantsa | Tulog
        pagkatapos ng klase pumunta sa library > Pagkatapos ng klase pumunta sa library
        uminom ng gamot pagkatapos kumain > Uminom ng gamot pagkatapos kumain
        hindi pa tapos yung report > Hindi pa tapos yung report
        di tapos yung report > Di tapos yung report
        tapos ko na yung assignment > Tapos ko na yung assignment
        tapos kong labhan > Tapos kong labhan
        maglaba tapos yung pinggan > Maglaba | Yung pinggan
        visit Lola next weekend > Visit Lola next weekend
        buy the next book > Buy the next book
        ano oras ang flight ni Papa > Ano oras ang flight ni Papa
        ER checkup ni Papa > ER checkup ni Papa
        eer call Ana > Call Ana
        submit sa Brgy. San Roque office > Submit sa Brgy. San Roque office
        interview with Prof. Santos > Interview with Prof. Santos
        exam next week > Exam next week
        see the dentist next Friday then buy vitamins > See the dentist next Friday | Buy vitamins
        park next to the gate > Park next to the gate
        print the form after that sign it > Print the form | Sign it
        pay 1,000 pesos to Ana > Pay 1,000 pesos to Ana
        buy 1,5 kg rice, 2 onions > Buy 1,5 kg rice | 2 onions
        budget is 3.50 per piece. buy ten. > Budget is 3.50 per piece | Buy ten
        meet at 3 p.m. in the lobby > Meet at 3 p.m. in the lobby
        ask Dr. Reyes about the results > Ask Dr. Reyes about the results
        email Ms. Cruz. print the slides. > Email Ms. Cruz | Print the slides
        did Ana pay? ask Ben > Did Ana pay? | Ask Ben
        tapos bili ng kape > Bili ng kape
        and then lock the door > Lock the door
        then > 
        um > 
        bumili ng load, tapos i-send yung file kay Sir then mag-review > Bumili ng load | I-send yung file kay Sir | Mag-review
        mag-grocery tapos drop by the pharmacy, then uwi na > Mag-grocery | Drop by the pharmacy | Uwi na
        strengthen the core > Strengthen the core
        authentic adobo recipe > Authentic adobo recipe
        hanggang matapos ang ulan > Hanggang matapos ang ulan
        paper; scissors; glue > Paper | Scissors | Glue
        Wash the car! Feed the dog! > Wash the car | Feed the dog
        buy umbrella > Buy umbrella
        and or or > Or or
    """.trimIndent().lines().map { line -> line.split(" >").let { it[0] to it[1].split("|").map(String::trim).filter(String::isNotEmpty) } }

    @Test
    fun `more than forty sentences are split as expected`() {
        assertTrue("${sentences.size}", sentences.size >= 40)
        val wrong = sentences.mapNotNull { (said, items) -> tidy(said).takeIf { it != items }?.let { "$said -> $it" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `tidying again changes nothing`() = sentences.flatMap { tidy(it.first) }.forEach { assertEquals(listOf(it), tidy(it)) }

    @Test
    fun `and is only offered`() {
        assertTrue(canSplit("Gatas at itlog"))
        assertEquals(listOf("Gatas", "Itlog", "Tinapay"), splitAtAnd("Gatas at itlog and tinapay"))
        assertFalse(canSplit("Batman"))
    }

    @Test
    fun `very long speech is cut between words and nothing is lost`() {
        val long = List(400) { "salita$it" }.joinToString(" ")
        val parts = tidy(long)
        assertTrue(parts.all { it.length <= MAX_ITEM })
        assertEquals(long, parts.joinToString(" ").replaceFirstChar(Char::lowercaseChar))
        assertEquals(1200, tidy("a".repeat(1200)).sumOf { it.length })
    }
}
