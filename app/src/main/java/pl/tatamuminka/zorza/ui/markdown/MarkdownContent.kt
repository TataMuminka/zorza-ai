package pl.tatamuminka.zorza.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.data.WebSource
import pl.tatamuminka.zorza.markdown.ListItem
import pl.tatamuminka.zorza.markdown.Markdown
import pl.tatamuminka.zorza.markdown.MdBlock
import pl.tatamuminka.zorza.markdown.MdInline

/** Renders markdown text produced by a model using the active Material theme. */
@Composable
fun MarkdownContent(text: String, modifier: Modifier = Modifier, sources: List<WebSource> = emptyList()) {
    val blocks = remember(text) { Markdown.parse(text) }
    val sourceUrls = remember(sources) {
        sources.mapIndexed { index, source -> (index + 1) to source.url }.toMap()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph -> InlineText(block.inlines, MaterialTheme.typography.bodyLarge, sourceUrls)
                is MdBlock.Heading -> InlineText(block.inlines, headingStyle(block.level), sourceUrls)
                is MdBlock.CodeBlock -> CodeBlockView(block.language, block.code)
                is MdBlock.ListBlock -> ListBlockView(block.ordered, block.items, sourceUrls)
                is MdBlock.Quote -> QuoteBlock(block.inlines, sourceUrls)
                MdBlock.Divider -> HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun headingStyle(level: Int) = when (level) {
    1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
    2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
    3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
}

@Composable
private fun InlineText(
    inlines: List<MdInline>,
    style: androidx.compose.ui.text.TextStyle,
    sourceUrls: Map<Int, String> = emptyMap(),
) {
    val annotated = rememberAnnotated(inlines, sourceUrls)
    Text(text = annotated, style = style, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun rememberAnnotated(inlines: List<MdInline>, sourceUrls: Map<Int, String> = emptyMap()): AnnotatedString {
    val scheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    return remember(inlines, sourceUrls, scheme.primary, scheme.surfaceContainerHigh) {
        buildAnnotatedString { appendInlines(inlines, scheme.primary, scheme.surfaceContainerHigh, uriHandler, sourceUrls) }
    }
}

private val CITATION = Regex("\\[(\\d{1,2})]")

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    linkColor: Color,
    codeBackground: Color,
    uriHandler: androidx.compose.ui.platform.UriHandler,
    sourceUrls: Map<Int, String> = emptyMap(),
) {
    inlines.forEach { inline ->
        when (inline) {
            is MdInline.Text -> appendTextWithCitations(inline.text, sourceUrls, linkColor, uriHandler)
            is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInlines(inline.children, linkColor, codeBackground, uriHandler, sourceUrls)
            }
            is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(inline.children, linkColor, codeBackground, uriHandler, sourceUrls)
            }
            is MdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(inline.children, linkColor, codeBackground, uriHandler, sourceUrls)
            }
            is MdInline.Code -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground),
            ) {
                append(inline.text)
            }
            is MdInline.Link -> {
                // Only well-known web/mail schemes are clickable; anything else
                // from model output would crash Android's Uri handler.
                val url = inline.url.trim()
                val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
                val allowed = scheme == "http" || scheme == "https" || scheme == "mailto"
                if (!allowed) {
                    appendInlines(inline.children, linkColor, codeBackground, uriHandler, sourceUrls)
                } else {
                    val annotation = LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                        linkInteractionListener = { runCatching { uriHandler.openUri(url) } },
                    )
                    withLink(annotation) {
                        appendInlines(inline.children, linkColor, codeBackground, uriHandler, sourceUrls)
                    }
                }
            }
        }
    }
}

/** Renders [n] citation markers as links to the matching web sources. */
private fun AnnotatedString.Builder.appendTextWithCitations(
    text: String,
    sourceUrls: Map<Int, String>,
    linkColor: Color,
    uriHandler: androidx.compose.ui.platform.UriHandler,
) {
    if (sourceUrls.isEmpty() || !text.contains('[')) {
        append(text)
        return
    }
    var last = 0
    for (match in CITATION.findAll(text)) {
        val index = match.groupValues[1].toIntOrNull() ?: continue
        val url = sourceUrls[index] ?: continue
        if (match.range.first > last) append(text.substring(last, match.range.first))
        val annotation = LinkAnnotation.Url(
            url = url,
            styles = TextLinkStyles(style = SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)),
            linkInteractionListener = { runCatching { uriHandler.openUri(url) } },
        )
        withLink(annotation) { append(match.value) }
        last = match.range.last + 1
    }
    if (last < text.length) append(text.substring(last))
}

@Composable
private fun ListBlockView(ordered: Boolean, items: List<ListItem>, sourceUrls: Map<Int, String> = emptyMap()) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth().padding(start = (item.indent * 16).dp)) {
                Text(
                    text = if (ordered) "${index + 1}." else "•",
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.width(24.dp),
                )
                Text(
                    text = rememberAnnotated(item.inlines, sourceUrls),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QuoteBlock(inlines: List<MdInline>, sourceUrls: Map<Int, String> = emptyMap()) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(scheme.primary.copy(alpha = 0.5f)),
        )
        Text(
            text = rememberAnnotated(inlines, sourceUrls),
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun CodeBlockView(language: String?, code: String) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.85f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.7f), shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) {
                Text(stringResource(R.string.copy), style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurface,
            )
        }
    }
}
