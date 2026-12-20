package com.bomzheg.pancakes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Dough = Color(0xFFF6E7BE)
private val Golden = Color(0xFFD99A3E)
private val Coal = Color(0xFF1E1712)
private val Crust = Color(0xFF8A5A22)

val PancakeColors = lightColorScheme(
    primary = Color(0xFFA0522D), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDB0), onPrimaryContainer = Color(0xFF4E2A0E),
    secondaryContainer = Color(0xFFFFE9B8), onSecondaryContainer = Color(0xFF4E2A0E),
    background = Color(0xFFFFF8EE), surface = Color(0xFFFFF8EE),
    surfaceContainerLow = Color(0xFFFFF1DC), surfaceContainer = Color(0xFFFCEBD2),
    surfaceContainerHighest = Color(0xFFFAE5C6), outline = Color(0xFFBF9B6F),
)

@Composable
private fun Modifier.tap(onClick: () -> Unit) =
    clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)

@Composable
fun Rater(q: Question, value: Int, onChange: (Int) -> Unit) = when (q.kind) {
    Style.STARS -> StarRating(q.max, value, onChange)
    Style.DONENESS -> DonenessScale(value, onChange)
    Style.THICKNESS -> ThicknessScale(value, onChange)
    Style.SCALE -> NumberScale(q.max, value, onChange)
}

@Composable
fun StarRating(max: Int, value: Int, onChange: (Int) -> Unit) = Row {
    (1..max).forEach { i ->
        val scale = remember { Animatable(1f) }
        val color by animateColorAsState(if (i <= value) Color(0xFFFFB300) else Color(0xFFE0D3C2), label = "star")
        LaunchedEffect(value) {
            if (i <= value) {
                delay(i * 70L)
                scale.animateTo(1.6f, tween(110))
                scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
            }
        }
        Box(Modifier.size(56.dp).tap { onChange(i) }, Alignment.Center) {
            Text(
                "★", color = color, fontSize = 44.sp,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale.value; scaleY = scale.value
                    rotationZ = (scale.value - 1f) * 120f
                },
            )
        }
    }
}

fun donenessColor(v: Int): Color =
    if (v <= 5) lerp(Dough, Golden, (v - 1) / 4f) else lerp(Golden, Coal, (v - 5) / 5f)

@Composable
private fun Ends(left: String, mid: String, right: String) =
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        listOf(left, mid, right).forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
    }

@Composable
private fun Selected(v: Int) = Box(
    Modifier.size(30.dp).background(Color.White, CircleShape), Alignment.Center,
) { Text("$v", fontWeight = FontWeight.Bold, color = Color.Black) }

@Composable
fun DonenessScale(value: Int, onChange: (Int) -> Unit) = Column {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
        (1..10).forEach { v ->
            val c = donenessColor(v)
            Box(Modifier.weight(1f).height(52.dp).background(c).tap { onChange(v) }, Alignment.Center) {
                if (v == value) Selected(v)
                else Text("$v", color = if (c.luminance() > 0.35f) Color.Black else Color.White)
            }
        }
    }
    Ends("сырые", "идеально", "угли")
}

/** Side view of a pancake slice: thin edge at 1, thick at 10. */
@Composable
fun ThicknessScale(value: Int, onChange: (Int) -> Unit) = Column {
    Box(Modifier.fillMaxWidth()) {
        Column {
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val w = size.width
                val h = size.height
                val thin = h * 0.08f
                val pancake = Path().apply {
                    moveTo(0f, h / 2 - thin / 2)
                    quadraticTo(w * 0.55f, h * 0.22f, w, 0f)
                    lineTo(w, h)
                    quadraticTo(w * 0.55f, h * 0.78f, 0f, h / 2 + thin / 2)
                    close()
                }
                clipPath(pancake) {
                    drawRect(Brush.verticalGradient(listOf(Golden, Color(0xFFF8E2A8), Color(0xFFF8E2A8), Golden)))
                    // little bubbles in the dough
                    listOf(0.35f to 0.5f, 0.5f to 0.38f, 0.62f to 0.6f, 0.74f to 0.32f, 0.82f to 0.66f, 0.91f to 0.45f)
                        .forEach { (fx, fy) -> drawCircle(Color(0xFFE6BE70), radius = h * 0.06f, center = Offset(w * fx, h * fy)) }
                    if (value > 0) {
                        val seg = w / 10
                        drawRect(Color.White.copy(alpha = 0.55f), Offset(seg * (value - 1), 0f), Size(seg, h))
                    }
                }
                drawPath(pancake, Crust, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                (1..10).forEach { v ->
                    Box(Modifier.weight(1f).height(32.dp), Alignment.Center) {
                        if (v == value) Box(Modifier.size(30.dp).background(Golden, CircleShape), Alignment.Center) {
                            Text("$v", fontWeight = FontWeight.Bold, color = Color.White)
                        } else Text("$v", color = Crust)
                    }
                }
            }
        }
        Row(Modifier.matchParentSize()) {
            (1..10).forEach { v -> Box(Modifier.weight(1f).fillMaxHeight().tap { onChange(v) }) }
        }
    }
    Ends("тонкие", "идеально", "толстые")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberScale(max: Int, value: Int, onChange: (Int) -> Unit) = FlowRow {
    (1..max).forEach { v ->
        FilterChip(value == v, { onChange(v) }, { Text("$v") }, Modifier.padding(end = 4.dp))
    }
}
