package com.studyapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studyapp.R

object C {
    val Bg = Color(0xFF000000)
    val Card = Color(0xFF1B1C1D)
    val Surface = Color(0xFF1C1C1E)
    val SurfaceHi = Color(0xFF2C2C2E)
    val Stroke = Color(0x1AFFFFFF)
    val Text = Color.White
    val Dim = Color(0xFF8E8E8F)
    val Accent = Color(0xFF3B82F6)
    val AccentSoft = Color(0x293B82F6)
    val Done = Color(0xFF22C55E)
    val Danger = Color(0xFFEF4444)
    val Warn = Color(0xFFEAB308)
    val Code = Color(0xFF0B0C0E)
    val Math = Color(0xFFBFD4FF)
}

/** Muted tints for folder icons. The app keeps one accent; these only colour folder glyphs. */
fun folderTint(key: String): Color = when (key) {
    "amber" -> Color(0xFFD6A84B)
    "moss" -> Color(0xFF8FA36B)
    "slate" -> Color(0xFF7E9BC4)
    "lavender" -> Color(0xFFA596D6)
    "teal" -> Color(0xFF5BB5A8)
    "coral" -> Color(0xFFE0836A)
    "rose" -> Color(0xFFD67C98)
    else -> Color(0xFF7E9BC4)
}

@OptIn(ExperimentalTextApi::class)
val Manrope = FontFamily(listOf(400, 500, 600, 700, 800).map { w ->
    Font(R.font.manrope, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
})

object T {
    val title = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, color = C.Text)
    val h2 = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Text)
    val h3 = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = C.Text)
    val body = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 26.sp, color = C.Text)
    val row = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = C.Text)
    val small = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = C.Dim)
    val label = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.4.sp, color = C.Dim)
}

@Composable
fun StudyTheme(content: @Composable () -> Unit) {
    val t = TextStyle(fontFamily = Manrope, color = C.Text)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = Color.White, background = C.Bg, onBackground = C.Text,
            surface = C.Surface, onSurface = C.Text, surfaceVariant = C.SurfaceHi, onSurfaceVariant = C.Dim,
            surfaceContainerHigh = C.Surface, outline = C.Stroke,
        ),
        typography = Typography(
            bodyLarge = t.copy(fontSize = 16.sp), bodyMedium = t.copy(fontSize = 14.sp), bodySmall = t.copy(fontSize = 12.sp),
            titleLarge = t.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), titleMedium = t.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            labelLarge = t.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), headlineSmall = t.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
        ),
        content = content,
    )
}

/** Lit fill from the design system: lighter at the top edge, hairline highlight border. */
fun Modifier.litFill(shape: Shape): Modifier = this.clip(shape)
    .background(Brush.verticalGradient(listOf(lerp(C.Accent, Color.White, 0.3f), C.Accent, C.Accent)))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.4f), Color.White.copy(alpha = 0.04f))), shape)

/** Springy press feedback shared by every tappable thing. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tap(onClick: (() -> Unit)?, onLong: (() -> Unit)? = null, enabled: Boolean = true): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.965f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "tap")
    this.scale(s).combinedClickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick ?: {}, onLongClick = onLong)
}

val R16 = RoundedCornerShape(16.dp)
val R28 = RoundedCornerShape(28.dp)
val Pill = RoundedCornerShape(50)
