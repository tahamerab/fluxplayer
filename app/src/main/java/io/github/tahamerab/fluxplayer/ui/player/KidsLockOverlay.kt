package io.github.tahamerab.fluxplayer.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class RipplePoint(val id: Long, val offset: Offset)

/**
 * MX Kids Lock overlay: swallows every touch (gestures + HUD stay dead) and
 * unlocks ONLY via the 4-corner clockwise sequence TL → TR → BR → BL within a
 * 5-second window. After corner 1 lands, subtle numbered hints appear in the
 * corners so the parent always knows the way out. Optional playful ripples
 * bloom wherever the child taps.
 */
@Composable
fun KidsLockOverlay(effectsEnabled: Boolean, onUnlock: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    var deadline by remember { mutableStateOf(0L) }
    var ripples by remember { mutableStateOf<List<RipplePoint>>(emptyList()) }
    var nextId by remember { mutableStateOf(0L) }
    val scope = rememberCoroutineScope()

    Box(
        Modifier.fillMaxSize().background(Color.Transparent)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (effectsEnabled) {
                        val id = nextId++
                        ripples = ripples + RipplePoint(id, offset)
                        scope.launch {
                            kotlinx.coroutines.delay(700)
                            ripples = ripples.filter { it.id != id }
                        }
                    }
                    val w = size.width; val h = size.height
                    val corner = when {
                        offset.x < w * 0.18f && offset.y < h * 0.18f -> 0 // TL
                        offset.x > w * 0.82f && offset.y < h * 0.18f -> 1 // TR
                        offset.x > w * 0.82f && offset.y > h * 0.82f -> 2 // BR
                        offset.x < w * 0.18f && offset.y > h * 0.82f -> 3 // BL
                        else -> -1
                    }
                    val now = System.currentTimeMillis()
                    if (step > 0 && now > deadline) step = 0
                    if (corner >= 0) {
                        if (corner == step) {
                            step++
                            deadline = now + 5_000
                            if (step >= 4) { step = 0; onUnlock() }
                        } else {
                            step = if (corner == 0) 1 else 0
                            if (step == 1) deadline = now + 5_000
                        }
                    }
                }
            }
    ) {
        if (effectsEnabled) {
            ripples.forEach { point ->
                key(point.id) {
                    val anim = remember { Animatable(0f) }
                    LaunchedEffect(point.id) { anim.animateTo(1f, animationSpec = tween(650)) }
                    Canvas(Modifier.fillMaxSize()) {
                        val r = 12f + anim.value * 90f
                        drawCircle(
                            color = Color(0xFF03A9F4).copy(alpha = (1f - anim.value) * 0.8f),
                            radius = r, center = point.offset, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f)
                        )
                        drawCircle(
                            color = Color(0xFFFFEB3B).copy(alpha = (1f - anim.value) * 0.5f),
                            radius = r * 0.55f, center = point.offset
                        )
                    }
                }
            }
        }
        if (step in 1..3) {
            val alignments = listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomEnd, Alignment.BottomStart)
            alignments.forEachIndexed { i, align ->
                Box(
                    Modifier.align(align).padding(18.dp).size(38.dp)
                        .background(
                            if (i < step) Color(0xFF03A9F4) else Color(0x55000000),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
