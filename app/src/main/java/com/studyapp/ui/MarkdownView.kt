package com.studyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.LinkInteractionListener
import com.studyapp.core.*

/** Everything a rendered note needs from the app: link resolution and opening. */
class LinkCtx(
    val resolves: (String) -> Boolean,
    val onWiki: (String) -> Unit,
    val onUrl: (String) -> Unit,
)

private fun AnnotatedString.Builder.appendInline(items: List<Inline>, ctx: LinkCtx) {
    for (x in items) when (x) {
        is TextI -> append(x.s)
        is BoldI -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(x.c, ctx) }
        is ItalicI -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(x.c, ctx) }
        is StrikeI -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(x.c, ctx) }
        is CodeI -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = C.SurfaceHi, fontSize = 14.sp)) { append(" ${x.s} ") }
        is MathI -> withStyle(SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = C.Math)) { append(MathText.toReadable(x.latex)) }
        is LinkI -> {
            val safe = Safe.link(x.url)
            if (safe == null) appendInline(x.label, ctx)   // blocked scheme: keep the words, drop the link
            else withLink(LinkAnnotation.Clickable(safe, TextLinkStyles(SpanStyle(color = C.Accent, textDecoration = TextDecoration.Underline)), LinkInteractionListener { ctx.onUrl(safe) })) { appendInline(x.label, ctx) }
        }
        is WikiI -> {
            val ok = ctx.resolves(x.target)
            val style = SpanStyle(color = if (ok) C.Accent else C.Danger, textDecoration = if (ok) TextDecoration.Underline else TextDecoration.LineThrough)
            withLink(LinkAnnotation.Clickable(x.target, TextLinkStyles(style), LinkInteractionListener { ctx.onWiki(x.target) })) { append(x.label + if (ok) "" else " (missing)") }
        }
    }
}

fun inlineText(items: List<Inline>, ctx: LinkCtx): AnnotatedString = buildAnnotatedString { appendInline(items, ctx) }

@Composable
fun MarkdownView(text: String, ctx: LinkCtx, modifier: Modifier = Modifier) {
    val blocks = remember(text) { Markdown.parse(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) { blocks.forEach { MdBlock(it, ctx) } }
}

@Composable
private fun MdBlock(b: Md, ctx: LinkCtx) {
    when (b) {
        is HeadingMd -> {
            val size = when (b.level) { 1 -> 28.sp; 2 -> 23.sp; 3 -> 19.sp; 4 -> 17.sp; else -> 16.sp }
            Text(inlineText(b.c, ctx), style = T.h2.copy(fontSize = size, lineHeight = size * 1.3f), modifier = Modifier.padding(top = if (b.level <= 2) 8.dp else 2.dp))
        }
        is ParaMd -> Text(inlineText(b.c, ctx), style = T.body)
        is ListMd -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            b.items.forEach { it ->
                Row(Modifier.padding(start = (it.level * 18).dp)) {
                    Text(if (it.ordered) "${it.number}." else "•", style = T.body.copy(color = C.Dim), modifier = Modifier.width(26.dp))
                    Text(inlineText(it.c, ctx), style = T.body)
                }
            }
        }
        is QuoteMd -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(R16).background(C.Accent.copy(alpha = 0.6f)))
            Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { b.blocks.forEach { MdBlock(it, ctx) } }
        }
        is CodeMd -> CodeCard(b.lang, b.code, "")
        is MathMd -> MathCard(b.latex, "")
        is TableMd -> TableView(b.headers.map { inlineText(it, ctx) }, b.rows.map { r -> r.map { inlineText(it, ctx) } })
        RuleMd -> Box(Modifier.fillMaxWidth().height(1.dp).background(C.Stroke))
    }
}

@Composable
fun TableView(headers: List<AnnotatedString>, rows: List<List<AnnotatedString>>) {
    Column(Modifier.clip(R16).background(C.Card).horizontalScroll(rememberScrollState())) {
        Row(Modifier.background(C.SurfaceHi)) { headers.forEach { Cell(it, true) } }
        rows.forEach { r -> Row { r.forEach { Cell(it, false) } } }
    }
}

@Composable
private fun Cell(t: AnnotatedString, head: Boolean) {
    Box(Modifier.widthIn(min = 110.dp, max = 260.dp).padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
        Text(t, style = T.body.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = if (head) FontWeight.Bold else FontWeight.Normal))
    }
}
