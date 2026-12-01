package com.connor.reminders

/** Minimal markdown model for reminder notes. Storage is raw markdown;
 *  this parses only what the approved rich-text design renders:
 *  paragraphs, headings (# / ##), numbered and bulleted lists, and
 *  **bold** inline. Anything else is plain paragraph text, so plain
 *  bodies without markdown render exactly as before. */
object Markdown {
    data class Span(val text: String, val bold: Boolean = false)

    sealed class Block {
        data class Heading(val level: Int, val spans: List<Span>) : Block()
        data class Paragraph(val spans: List<Span>) : Block()
        data class Numbered(val number: Int, val spans: List<Span>) : Block()
        data class Bullet(val spans: List<Span>) : Block()
    }

    private val numberedRe = Regex("""^(\d+)\.\s+(.*)$""")
    private val bulletRe = Regex("""^[-*]\s+(.*)$""")
    private val headingRe = Regex("""^(#{1,6})\s+(.*)$""")

    fun parseInline(text: String): List<Span> {
        val out = mutableListOf<Span>()
        var i = 0
        while (i < text.length) {
            val start = text.indexOf("**", i)
            if (start < 0) { out += Span(text.substring(i)); break }
            val end = text.indexOf("**", start + 2)
            if (end < 0) { out += Span(text.substring(i)); break }
            if (start > i) out += Span(text.substring(i, start))
            out += Span(text.substring(start + 2, end), bold = true)
            i = end + 2
        }
        return out.filter { it.text.isNotEmpty() }
    }

    fun parse(body: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val para = mutableListOf<String>()
        fun flush() {
            if (para.isNotEmpty()) {
                blocks += Block.Paragraph(parseInline(para.joinToString(" ")))
                para.clear()
            }
        }
        for (raw in body.lines()) {
            val line = raw.trim()
            val h = headingRe.matchEntire(line)
            val n = numberedRe.matchEntire(line)
            val b = bulletRe.matchEntire(line)
            when {
                line.isEmpty() -> flush()
                h != null -> { flush(); blocks += Block.Heading(h.groupValues[1].length, parseInline(h.groupValues[2])) }
                n != null -> { flush(); blocks += Block.Numbered(n.groupValues[1].toInt(), parseInline(n.groupValues[2])) }
                b != null -> { flush(); blocks += Block.Bullet(parseInline(b.groupValues[1])) }
                else -> para += line
            }
        }
        flush()
        return blocks
    }

    /** True when the body uses markdown formatting (or is a multi-
     *  paragraph note). Plain one-line bodies are not formatted notes. */
    fun isFormatted(body: String): Boolean {
        if (body.isBlank()) return false
        if (body.contains("**")) return true
        return body.lines().any { line ->
            val t = line.trim()
            headingRe.matches(t) || numberedRe.matches(t) || bulletRe.matches(t)
        }
    }

    fun plainText(body: String): String =
        parse(body).joinToString(" ") { block ->
            val spans = when (block) {
                is Block.Heading -> block.spans
                is Block.Paragraph -> block.spans
                is Block.Numbered -> block.spans
                is Block.Bullet -> block.spans
            }
            spans.joinToString("") { it.text }
        }

    /** One-line preview for list rows: first block, markers stripped. */
    fun preview(body: String): String {
        val first = parse(body).firstOrNull() ?: return ""
        val spans = when (first) {
            is Block.Heading -> first.spans
            is Block.Paragraph -> first.spans
            is Block.Numbered -> first.spans
            is Block.Bullet -> first.spans
        }
        return spans.joinToString("") { it.text }.trim()
    }
}
