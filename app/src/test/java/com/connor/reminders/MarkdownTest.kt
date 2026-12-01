package com.connor.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    companion object {
        val SAMPLE = """
The filter cycle should be finished by now (it runs about 2 hours and stops on its own).

1. Turn off the supply valve and open the housing.
2. Let the housing drain for 10 minutes before testing; measuring right away reads trapped pressure and gives a fake good result.
3. Fit the new cartridge and run the Flush cycle: standard media, pressure, 40.
4. Compare with the baseline numbers.

**Baseline numbers:** **8.4 psi**, flow **92%**, rating **A**, **1.2 L** per minute, **0.03 bar** drop

**If it worked:** pressure back near **12.0 psi** and flow up by a lot: reopen the supply valve and run the tap for a minute.

**If it didn't:** numbers about where they were: the flush did not clear it and the cartridge gets replaced.
""".trimIndent()
    }

    @Test
    fun sampleParsesIntoSeparateBlocks() {
        val blocks = Markdown.parse(SAMPLE)
        val numbered = blocks.filterIsInstance<Markdown.Block.Numbered>()
        assertEquals(listOf(1, 2, 3, 4), numbered.map { it.number })
        assertTrue(numbered[0].spans.joinToString("") { it.text }.startsWith("Turn off the supply valve"))
        // Intro paragraph + 4 numbered + 3 outcome/numbers paragraphs.
        assertEquals(1 + 4 + 3, blocks.size)
        val paragraphs = blocks.filterIsInstance<Markdown.Block.Paragraph>()
        assertTrue(paragraphs.any { p -> p.spans.any { it.bold && it.text == "8.4 psi" } })
        assertTrue(paragraphs.any { p -> p.spans.any { it.bold && it.text == "If it worked:" } })
        assertTrue(paragraphs.any { p -> p.spans.any { it.bold && it.text == "If it didn't:" } })
    }

    @Test
    fun headingsAndBullets() {
        val blocks = Markdown.parse("# Title\n\n- one\n- two\n\n## Sub\n\nplain")
        assertTrue(blocks[0] is Markdown.Block.Heading)
        assertEquals(1, (blocks[0] as Markdown.Block.Heading).level)
        assertEquals(2, blocks.filterIsInstance<Markdown.Block.Bullet>().size)
        assertEquals(2, (blocks[3] as Markdown.Block.Heading).level)
    }

    @Test
    fun formattedDetectionAndPreview() {
        assertTrue(Markdown.isFormatted(SAMPLE))
        assertFalse(Markdown.isFormatted("take it out"))
        assertFalse(Markdown.isFormatted(""))
        assertEquals(
            "The filter cycle should be finished by now (it runs about 2 hours and stops on its own).",
            Markdown.preview(SAMPLE),
        )
        assertEquals("take it out", Markdown.preview("take it out"))
    }

    @Test
    fun plainBodyParsesAsSingleParagraph() {
        val blocks = Markdown.parse("You can take Tylenol now")
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is Markdown.Block.Paragraph)
    }
}
