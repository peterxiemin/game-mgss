package com.mgss.haunteddorm.ui.gl3d

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun Dorm3DOverlay(snapshot: () -> RenderSnapshot3D?, modifier: Modifier = Modifier) {
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            strokeJoin = Paint.Join.ROUND
        }
    }
    Canvas(modifier) {
        val frame = snapshot() ?: return@Canvas
        val camera = frame.camera
        val labelSize = 10.dp.toPx()
        val arrowAlpha = 0.66f + sin(frame.time * 5f) * 0.31f

        fun anchor(at: Vec3): Offset? {
            val p = camera.project(at, size.width, size.height) ?: return null
            val sideMargin = 16.dp.toPx()
            val topSafeY = 118.dp.toPx()
            val bottomSafeY = (size.height - 40.dp.toPx()).coerceAtLeast(topSafeY)
            return Offset(p.x, p.y).takeIf {
                it.x in -sideMargin..size.width + sideMargin && it.y in topSafeY..bottomSafeY
            }
        }

        fun upgrade(at: Offset) {
            val bob = sin(frame.time * 5f) * 2.dp.toPx()
            label("⬆", at - Offset(0f, labelSize + bob), labelSize * 1.05f, DormTokens.SafeGreen.copy(alpha = arrowAlpha), paint)
        }

        for (room in frame.rooms) {
            val door = room.door
            if (!door.broken && (door.closed || room.isPlayerRoom || room.isWatchedRoom || door.underAttack > 0f)) {
                anchor(door.pose(frame.time).frameCenter + Vec3.UP * 1.10f)?.let { at ->
                    label("门L${door.level}", at, labelSize, DormTokens.TextPrimary, paint)
                    bar(at + Offset(0f, 2.dp.toPx()), 43.dp.toPx(), 4.dp.toPx(), door.hpRatio,
                        if (door.underAttack > 0f && door.hpRatio < 0.3f) DormTokens.DangerCrimson else DormTokens.ShieldCyan)
                    if (door.canUpgrade) upgrade(at)
                }
            }
            val bed = room.bed
            if (bed.sleepingAvatar != null || room.isPlayerRoom || room.isWatchedRoom) {
                anchor(bed.tile.center3D(0.86f))?.let { at ->
                    label(if (bed.sleepingAvatar == null) "床L${bed.level}" else "床L${bed.level} · Zzz",
                        at, labelSize * 0.94f, DormTokens.GoldYellow, paint)
                    if (bed.canUpgrade) upgrade(at)
                }
            }
            for (building in room.buildings) {
                anchor(building.tile.center3D(0.62f))?.let { at ->
                    label(if (building.disabled) "⚡ L${building.level}" else "L${building.level}", at,
                        labelSize * 0.91f, if (building.disabled) DormTokens.WarningAmber else DormTokens.TextPrimary, paint)
                    if (building.canUpgrade) upgrade(at)
                }
            }
        }

        for (person in frame.survivors) {
            if (!person.isPlayer) continue
            anchor(person.position + Vec3.UP * 1.12f)?.let { at ->
                val radius = 10.dp.toPx()
                val center = at - Offset(0f, radius * 0.35f)
                drawCircle(DormTokens.CardSurface.copy(alpha = 0.93f), radius, center)
                drawCircle(DormTokens.SafeGreen, radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                label("我", center + Offset(0f, labelSize * 0.37f), labelSize, DormTokens.SafeGreen, paint)
            }
        }
        val ghost = frame.ghost
        if (ghost.visible) {
            anchor(ghost.position + Vec3.UP * (ghost.hover + 1.46f * ghost.visualScale))?.let { at ->
                val status = when {
                    ghost.raging -> " 狂暴中"
                    ghost.stunned -> " 眩晕"
                    ghost.rooted -> " 定身"
                    ghost.frosted -> " 冰霜"
                    else -> ""
                }
                val width = 68.dp.toPx()
                label("Lv.${ghost.level}$status", at, labelSize * 1.10f,
                    if (ghost.raging) DormTokens.GoldYellow else DormTokens.TextPrimary, paint)
                bar(at + Offset(0f, 2.dp.toPx()), width, 5.dp.toPx(), ghost.hpRatio, DormTokens.DangerCrimson)
                bar(at + Offset(0f, 7.dp.toPx()), width, 2.dp.toPx(), ghost.xpRatio, DormTokens.GhostPurple)
            }
        }
        for (text in frame.floatingTexts) {
            val rise = 1.05f + (1f - text.remaining) * 0.50f
            anchor(text.position + Vec3.UP * rise)?.let {
                label(text.text, it, labelSize * 1.12f, Color(text.color).copy(alpha = text.remaining), paint)
            }
        }
        if (frame.playerDoorDanger > 0f) {
            val pulse = (0.28f + 0.12f * sin(frame.time * 8f)) * frame.playerDoorDanger
            drawRect(Brush.radialGradient(
                0.28f to Color.Transparent,
                0.78f to DormTokens.DangerCrimson.copy(alpha = pulse * 0.52f),
                1f to DormTokens.DangerCrimson.copy(alpha = pulse),
                center = center, radius = hypot(size.width, size.height) * 0.5f
            ))
        }
    }
}

private fun DrawScope.label(text: String, position: Offset, size: Float, color: Color, paint: Paint) {
    drawIntoCanvas { canvas ->
        paint.textSize = size
        paint.strokeWidth = size * 0.23f
        paint.style = Paint.Style.STROKE
        paint.color = Color(0xEE0B0811).copy(alpha = color.alpha * 0.93f).toArgb()
        canvas.nativeCanvas.drawText(text, position.x, position.y, paint)
        paint.style = Paint.Style.FILL
        paint.color = color.toArgb()
        canvas.nativeCanvas.drawText(text, position.x, position.y, paint)
    }
}

private fun DrawScope.bar(topCenter: Offset, width: Float, height: Float, ratio: Float, color: Color) {
    val topLeft = topCenter - Offset(width * 0.5f, 0f)
    val corners = CornerRadius(height * 0.36f)
    drawRoundRect(Color(0xF0090810), topLeft, Size(width, height), corners)
    val inset = 1.dp.toPx().coerceAtMost(height * 0.23f)
    val value = (width - 2f * inset) * ratio
    if (value > 0f) {
        drawRoundRect(color, topLeft + Offset(inset, inset), Size(value, height - 2f * inset), corners)
    }
}
