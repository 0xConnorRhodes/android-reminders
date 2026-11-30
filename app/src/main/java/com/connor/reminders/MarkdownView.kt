package com.connor.reminders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

fun List<Markdown.Span>.toAnnotated(): AnnotatedString = buildAnnotatedString {
    for (span in this@toAnnotated) {
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(span.text) }
        else append(span.text)
    }
}

/** Renders a markdown reminder note: paragraphs, headings, numbered
 *  and bulleted lists, bold. Each block is its own Text so list items
 *  and outcome paragraphs stay visually separate. */
@Composable
fun MarkdownText(body: String, modifier: Modifier = Modifier) {
    val blocks = Markdown.parse(body)
    Column(modifier) {
        blocks.forEachIndexed { i, block ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            when (block) {
                is Markdown.Block.Heading -> Text(
                    block.spans.toAnnotated(),
                    style = if (block.level <= 1) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.titleSmall,
                )
                is Markdown.Block.Paragraph -> Text(
                    block.spans.toAnnotated(),
                    style = MaterialTheme.typography.bodyMedium,
                )
                is Markdown.Block.Numbered -> Row {
                    Text("${block.number}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text(block.spans.toAnnotated(), style = MaterialTheme.typography.bodyMedium)
                }
                is Markdown.Block.Bullet -> Row {
                    Text("\u2022", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(6.dp))
                    Text(block.spans.toAnnotated(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
