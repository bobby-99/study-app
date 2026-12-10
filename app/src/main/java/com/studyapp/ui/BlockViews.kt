package com.studyapp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.studyapp.core.*
import kotlinx.coroutines.delay

class BlockCtx(val links: LinkCtx, val loadImages: Boolean, val resolve: (String) -> LinkTarget?, val onOpen: (LinkTarget) -> Unit, val onCreateMissing: (String) -> Unit)

fun kindLabel(t: LinkTarget): String = when (t) { is NoteT -> "Note"; is QuestionT -> "Question"; is ProblemT -> "Problem" }

@Composable
fun BlockView(b: Block, ctx: BlockCtx) {
    when (b) {
        is MarkdownBlock -> MarkdownView(b.text, ctx.links)
        is ExplanationBlock -> Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("Explanation ${b.n}")
                if (b.title.isNotBlank()) Text(b.title, style = T.h3, modifier = Modifier.weight(1f))
            }
            MarkdownView(b.text, ctx.links)
        }
        is CodeBlock -> CodeCard(b.lang, b.code, b.caption)
        is MathBlock -> MathCard(b.latex, b.caption)
        is ImageBlock -> ImageCard(b, ctx.loadImages)
        is CalloutBlock -> {
            val (tint, label) = when (b.tone) { "tip" -> C.Done to "Tip"; "warn" -> C.Warn to "Warning"; else -> C.Accent to "Note" }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(R16).background(tint.copy(alpha = 0.10f))) {
                Box(Modifier.width(4.dp).fillMaxHeight().background(tint))
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label.uppercase(), style = T.label.copy(color = tint))
                    MarkdownView(b.text, ctx.links)
                }
            }
        }
        is TableBlock -> TableView(b.headers.map { inlineText(Markdown.inline(it), ctx.links) }, b.rows.map { r -> r.map { inlineText(Markdown.inline(it), ctx.links) } })
        is LinkBlock -> {
            val t = ctx.resolve(b.target)
            Row(Modifier.fillMaxWidth().clip(R16).background(C.Card).tap({ if (t != null) ctx.onOpen(t) else ctx.onCreateMissing(b.target) }).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (t is QuestionT || t is ProblemT) ChatGlyph(C.Accent) else DocGlyph(if (t != null) C.Accent else C.Danger)
                Column(Modifier.weight(1f)) {
                    Text(b.label.ifBlank { t?.title ?: b.target }, style = T.row)
                    Text(if (t != null) kindLabel(t) + " · " + t.folder.ifEmpty { "Notes" } else "Missing, tap to create", style = T.small.copy(color = if (t != null) C.Dim else C.Danger))
                }
            }
        }
        is StepperBlock -> StepperView(b.m, ctx)
        is QuizBlock -> QuizView(b.m, ctx)
        is TabsBlock -> TabsView(b.m, ctx)
        is UnknownBlock -> Column(Modifier.fillMaxWidth().clip(R16).border(1.dp, C.Stroke, R16).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${b.kind} block · shown as text".uppercase(), style = T.label)
            MarkdownView(b.markdown, ctx.links)
        }
    }
}

private val kwColor = Color(0xFFC586C0); private val strColor = Color(0xFF98C379); private val comColor = Color(0xFF8B95A5)
private val numColor = Color(0xFFE5C07B); private val typeColor = Color(0xFF61AFEF); private val annColor = Color(0xFFE06C75)

fun highlighted(lang: String, code: String): AnnotatedString = buildAnnotatedString {
    append(code)
    for (s in Highlighter.spans(lang, code)) {
        val c = when (s.type) { Tok.KEYWORD -> kwColor; Tok.STRING -> strColor; Tok.COMMENT -> comColor; Tok.NUMBER -> numColor; Tok.TYPE -> typeColor; Tok.ANNOTATION -> annColor }
        addStyle(SpanStyle(color = c, fontStyle = if (s.type == Tok.COMMENT) FontStyle.Italic else null), s.start, s.end)
    }
}

@Composable
fun CodeCard(lang: String, code: String, caption: String) {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val text = remember(lang, code) { highlighted(lang, code) }
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Code).border(1.dp, C.Stroke, R16)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lang.ifBlank { "text" }, style = T.label, modifier = Modifier.weight(1f))
            Box(Modifier.heightIn(min = 48.dp).tap({
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", code)); copied = true
            }).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text(if (copied) "Copied" else "Copy", style = T.small.copy(color = C.Accent)) }
        }
        Text(text, style = T.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp), softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 14.dp))
        if (caption.isNotBlank()) Text(caption, style = T.small, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
    }
}

@Composable
fun MathCard(latex: String, caption: String) {
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(16.dp)) {
        Text(MathText.toReadable(latex), style = T.body.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = C.Math), modifier = Modifier.horizontalScroll(rememberScrollState()))
        if (caption.isNotBlank()) Text(caption, style = T.small, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun ImageCard(b: ImageBlock, loadImages: Boolean) {
    val src = remember(b.url) { Safe.image(b.url) }
    val ctx = LocalContext.current
    var zoom by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        when (src) {
            is RemoteImage -> {
                val req = remember(src.url, loadImages) {
                    ImageRequest.Builder(ctx).data(src.url).networkCachePolicy(if (loadImages) CachePolicy.ENABLED else CachePolicy.DISABLED).build()
                }
                SubcomposeAsyncImage(
                    model = req, contentDescription = b.caption.ifBlank { "Image" }, contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(R16).tap({ zoom = true }),
                    loading = { Placeholder("Loading image…") },
                    error = { Placeholder(if (loadImages) "Image unavailable. Check the connection." else "Not saved for offline. Image loading is off in Settings.") },
                )
                if (zoom) ZoomDialog(req, b.caption) { zoom = false }
            }
            is LocalAsset -> Placeholder("Local image “${src.name}” is not imported yet.")
            BlockedImage -> Placeholder("Image link blocked: only https links and local assets are allowed.")
            NoImage -> Placeholder("No image link.")
        }
        if (b.caption.isNotBlank()) Text(b.caption, style = T.small, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
    }
}

@Composable
private fun Placeholder(msg: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(R16).background(C.Card).padding(16.dp), contentAlignment = Alignment.Center) { Text(msg, style = T.small) }
}

@Composable
private fun ZoomDialog(req: ImageRequest, caption: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).tap(onDismiss), contentAlignment = Alignment.Center) {
            SubcomposeAsyncImage(
                model = req, contentDescription = caption.ifBlank { "Zoomed image" }, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ -> scale = (scale * zoomChange).coerceIn(1f, 6f); off += pan }
                }.graphicsLayer { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y },
            )
        }
    }
}
