package com.studyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studyapp.core.*

/** Shows the code once and walks through it. The active lines get a bar AND a tint, and other lines dim. */
@Composable
fun StepperView(m: StepperModel, ctx: BlockCtx) {
    var i by rememberSaveable(m.id) { mutableStateOf(0) }
    val idx = i.coerceIn(0, m.steps.lastIndex)
    val step = m.steps[idx]
    val lines = remember(m.code) { m.code.split('\n') }
    val hl = remember(m.lang, m.code) { highlighted(m.lang, m.code) }
    val starts = remember(m.code) { var o = 0; lines.map { l -> val s = o; o += l.length + 1; s } }
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Step ${idx + 1} of ${m.steps.size}")
            if (m.title.isNotBlank()) Text(m.title, style = T.h3, modifier = Modifier.weight(1f))
        }
        Column(Modifier.fillMaxWidth().clip(R16).background(C.Code).horizontalScroll(scroll).padding(vertical = 8.dp)) {
            lines.forEachIndexed { n, line ->
                val no = n + 1
                val active = step.from > 0 && no in step.from..step.to
                Row(Modifier.then(if (step.from > 0 && !active) Modifier.alpha(0.45f) else Modifier).background(if (active) C.AccentSoft else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(3.dp).height(20.dp).background(if (active) C.Accent else Color.Transparent))
                    Text("$no", style = T.small.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp), modifier = Modifier.width(30.dp).padding(start = 6.dp))
                    Text(hl.subSequence(starts[n], starts[n] + line.length), style = T.body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp), softWrap = false, modifier = Modifier.padding(end = 14.dp))
                }
            }
        }
        if (step.title.isNotBlank()) Text(step.title, style = T.h3)
        if (step.text.isNotBlank()) MarkdownView(step.text, ctx.links)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Previous", { i = idx - 1 }, Modifier.weight(1f), enabled = idx > 0)
            LitButton(if (idx == m.steps.lastIndex) "Restart" else "Next", { i = if (idx == m.steps.lastIndex) 0 else idx + 1 }, Modifier.weight(1f))
        }
    }
}

/** Multiple choice with instant feedback. Results are not stored. */
@Composable
fun QuizView(m: QuizModel, ctx: BlockCtx) {
    val chosen: SnapshotStateMap<Int, Int> = remember(m.id) { mutableStateMapOf() }
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Quiz")
            if (m.title.isNotBlank()) Text(m.title, style = T.h3, modifier = Modifier.weight(1f))
        }
        m.questions.forEachIndexed { qi, q ->
            val picked = chosen[qi]
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${qi + 1}. ${q.q}", style = T.row.copy(lineHeight = 22.sp))
                q.options.forEachIndexed { oi, o ->
                    val right = picked != null && q.answer == oi
                    val wrong = picked == oi && q.answer >= 0 && q.answer != oi
                    val tint = if (right) C.Done else if (wrong) C.Danger else C.SurfaceHi
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(R16).background(if (right || wrong) tint.copy(alpha = 0.14f) else C.SurfaceHi)
                            .then(if (right || wrong) Modifier.border(1.dp, tint, R16) else Modifier)
                            .tap({ if (picked == null) chosen[qi] = oi }, enabled = picked == null).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(if (right) "✓" else if (wrong) "✗" else "${'A' + oi}", style = T.small.copy(color = if (right) C.Done else if (wrong) C.Danger else C.Dim, fontWeight = FontWeight.Bold), modifier = Modifier.width(18.dp))
                        Text(o, style = T.body.copy(fontSize = 15.sp, lineHeight = 21.sp), modifier = Modifier.weight(1f))
                    }
                }
                if (picked != null) {
                    val verdict = when { q.answer < 0 -> "No answer key for this one."; picked == q.answer -> "Correct."; else -> "Not quite. Answer: ${q.options[q.answer]}" }
                    Text(verdict, style = T.small.copy(color = if (picked == q.answer) C.Done else C.Text, fontWeight = FontWeight.SemiBold))
                    if (q.why.isNotBlank()) MarkdownView(q.why, ctx.links)
                }
            }
        }
        if (chosen.size == m.questions.size) {
            val (right, total) = Interactive.score(m, chosen)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (total > 0) "Score $right / $total" else "Done", style = T.h3, modifier = Modifier.weight(1f))
                GhostButton("Try again", { chosen.clear() })
            }
        }
    }
}

@Composable
fun TabsView(m: TabsModel, ctx: BlockCtx) {
    var sel by rememberSaveable(m.id) { mutableStateOf(0) }
    val i = sel.coerceIn(0, m.tabs.lastIndex)
    Column(Modifier.fillMaxWidth().clip(R16).background(C.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            m.tabs.forEachIndexed { k, t -> FilterToggle(t.label, k == i) { sel = k } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { m.tabs[i].blocks.forEach { BlockView(it, ctx) } }
    }
}
