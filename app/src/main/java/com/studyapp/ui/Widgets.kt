package com.studyapp.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studyapp.core.FolderColors

@Composable
fun RoundBtn(icon: ImageVector, desc: String, onClick: () -> Unit, lit: Boolean = false) {
    Box(
        Modifier.size(52.dp).then(if (lit) Modifier.litFill(CircleShape) else Modifier.clip(CircleShape).background(C.Surface).border(1.dp, C.Stroke, CircleShape))
            .tap(onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = if (lit) Color.White else C.Accent) }
}

@Composable
fun LitButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.height(52.dp).then(if (enabled) Modifier.litFill(Pill) else Modifier.clip(Pill).background(C.SurfaceHi)).tap(onClick, enabled = enabled).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.row, color = if (enabled) Color.White else C.Dim) }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(modifier.height(52.dp).clip(Pill).background(C.SurfaceHi).tap(onClick, enabled = enabled).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = T.row, color = if (enabled) C.Accent else C.Dim)
    }
}

@Composable
fun Chip(text: String, color: Color = C.Accent) {
    Box(Modifier.clip(Pill).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, style = T.small.copy(fontSize = 12.sp, color = color))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(), style = T.label, modifier = modifier.padding(start = 4.dp, top = 8.dp))

@Composable
fun TopRow(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = T.title, modifier = Modifier.weight(1f), maxLines = 1)
        trailing()
    }
}

@Composable
fun FolderGlyph(tint: Color, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        drawRoundRect(tint.copy(alpha = 0.55f), Offset(0f, h * 0.18f), Size(w * 0.42f, h * 0.3f), CornerRadius(w * 0.08f))
        drawRoundRect(tint, Offset(0f, h * 0.3f), Size(w, h * 0.58f), CornerRadius(w * 0.12f))
    }
}

@Composable
fun DocGlyph(tint: Color = C.Dim, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height; val sw = w * 0.08f
        drawRoundRect(tint, Offset(w * 0.18f, h * 0.1f), Size(w * 0.64f, h * 0.8f), CornerRadius(w * 0.1f), style = Stroke(sw))
        for (i in 0..2) drawLine(tint, Offset(w * 0.32f, h * (0.34f + i * 0.17f)), Offset(w * 0.68f, h * (0.34f + i * 0.17f)), sw, StrokeCap.Round)
    }
}

@Composable
fun ChatGlyph(tint: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        drawRoundRect(tint, Offset(w * 0.1f, h * 0.15f), Size(w * 0.8f, h * 0.55f), CornerRadius(w * 0.14f), style = Stroke(w * 0.09f))
        drawLine(tint, Offset(w * 0.3f, h * 0.72f), Offset(w * 0.24f, h * 0.9f), w * 0.09f, StrokeCap.Round)
    }
}

class TabItem(val label: String, val icon: @Composable (Color) -> Unit)

@Composable
fun FloatingTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(32.dp)
    BoxWithConstraints(
        modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp).fillMaxWidth().height(64.dp)
            .shadow(14.dp, shape).clip(shape).background(C.Surface.copy(alpha = 0.94f)).border(1.dp, C.Stroke, shape),
    ) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "tab")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().padding(4.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.13f)))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, it ->
                val col = if (i == selected) C.Accent else C.Dim
                Column(Modifier.weight(1f).fillMaxHeight().tap({ onSelect(i) }), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    it.icon(col)
                    Text(it.label, style = T.small.copy(fontSize = 11.sp, color = col))
                }
            }
        }
    }
}

class SheetAction(val label: String, val danger: Boolean = false, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String, actions: List<SheetAction>, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Surface, contentColor = C.Text) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(title, style = T.h3, maxLines = 1, modifier = Modifier.padding(bottom = 8.dp))
            extra()
            actions.forEach { a ->
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap({ onDismiss(); a.onClick() }), contentAlignment = Alignment.CenterStart) {
                    Text(a.label, style = T.row, color = if (a.danger) C.Danger else C.Text)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Palette row for folder colours. Selection is shown by a ring AND a check-style dot, never colour alone. */
@Composable
fun ColorPalette(current: String, onPick: (String?) -> Unit) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Text("Folder colour", style = T.small)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FolderColors.keys.forEach { k ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(folderTint(k)).then(if (k == current) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                        .tap({ onPick(k) }).semantics { contentDescription = k + if (k == current) ", selected" else "" },
                    contentAlignment = Alignment.Center,
                ) { if (k == current) Box(Modifier.size(8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) }
            }
            Box(Modifier.height(36.dp).clip(Pill).background(C.SurfaceHi).tap({ onPick(null) }).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text("Auto", style = T.small.copy(color = C.Text)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun TextPrompt(title: String, initial: String, confirm: String, label: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.Surface, titleContentColor = C.Text,
        title = { Text(title, style = T.h3) },
        text = {
            OutlinedTextField(
                v, { v = it }, singleLine = true, label = { Text(label) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Accent, unfocusedBorderColor = C.SurfaceHi, focusedTextColor = C.Text, unfocusedTextColor = C.Text, cursorColor = C.Accent, focusedLabelColor = C.Accent, unfocusedLabelColor = C.Dim),
            )
        },
        confirmButton = { TextButton({ if (v.isNotBlank()) onConfirm(v.trim()) }) { Text(confirm, color = C.Accent) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.Surface,
        title = { Text(title, style = T.h3) }, text = { Text(body, style = T.body.copy(fontSize = 15.sp)) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm, color = C.Danger) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = C.Dim) } },
    )
}

/** Pill-shaped single choice. The chosen option is lit AND bold, never colour alone. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(Pill).background(C.SurfaceHi).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            Box(Modifier.weight(1f).height(44.dp).then(if (i == selected) Modifier.litFill(Pill) else Modifier).tap({ onSelect(i) }), contentAlignment = Alignment.Center) {
                Text(o, style = T.small.copy(fontWeight = if (i == selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium, color = if (i == selected) Color.White else C.Dim), maxLines = 1)
            }
        }
    }
}

@Composable
fun FilterToggle(label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 40.dp).clip(Pill).background(if (on) C.AccentSoft else C.SurfaceHi).then(if (on) Modifier.border(1.dp, C.Accent, Pill) else Modifier).tap(onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text((if (on) "✓ " else "") + label, style = T.small.copy(color = if (on) C.Accent else C.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), maxLines = 1)
    }
}
