package com.mgss.haunteddorm.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.engine.GhostAttackAnimator
import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.model.BuildingInstance
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.DoorSide
import com.mgss.haunteddorm.game.model.DoorState
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.SurvivorState
import com.mgss.haunteddorm.game.model.TileType
import com.mgss.haunteddorm.game.model.VisualEffectType
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val altarGlowColors = listOf(DormTokens.DangerCrimson.copy(alpha = 0.45f), Color.Transparent)

data class SurvivorSpriteFrames(
    val idle: ImageBitmap,
    val stepLeft: ImageBitmap,
    val stepRight: ImageBitmap
)

data class DormSpriteAtlas(
    val ghost: ImageBitmap,
    val ghostAttack: ImageBitmap,
    val survivors: List<ImageBitmap>,
    val survivorFrames: List<SurvivorSpriteFrames>,
    val bed: ImageBitmap,
    val doorWood: ImageBitmap,
    val doorIron: ImageBitmap,
    val turret: ImageBitmap,
    val console: ImageBitmap,
    val repair: ImageBitmap,
    val mine: ImageBitmap,
    val techSprites: Map<BuildingType, ImageBitmap>
)

@Composable
fun rememberDormSpriteAtlas(): DormSpriteAtlas {
    val ghost = ImageBitmap.imageResource(R.drawable.sprite_ghost)
    val ghostAttack = ImageBitmap.imageResource(R.drawable.sprite_ghost_attack)
    val s0 = ImageBitmap.imageResource(R.drawable.sprite_survivor)
    val s1 = ImageBitmap.imageResource(R.drawable.sprite_survivor_2)
    val s2 = ImageBitmap.imageResource(R.drawable.sprite_survivor_3)
    val s0L = ImageBitmap.imageResource(R.drawable.sprite_survivor_step_l)
    val s0R = ImageBitmap.imageResource(R.drawable.sprite_survivor_step_r)
    val s1L = ImageBitmap.imageResource(R.drawable.sprite_survivor_2_step_l)
    val s1R = ImageBitmap.imageResource(R.drawable.sprite_survivor_2_step_r)
    val s2L = ImageBitmap.imageResource(R.drawable.sprite_survivor_3_step_l)
    val s2R = ImageBitmap.imageResource(R.drawable.sprite_survivor_3_step_r)
    val bed = ImageBitmap.imageResource(R.drawable.sprite_bed)
    val doorWood = ImageBitmap.imageResource(R.drawable.sprite_door_wood)
    val doorIron = ImageBitmap.imageResource(R.drawable.sprite_door_iron)
    val turret = ImageBitmap.imageResource(R.drawable.sprite_turret)
    val console = ImageBitmap.imageResource(R.drawable.sprite_console)
    val repair = ImageBitmap.imageResource(R.drawable.sprite_repair)
    val mine = ImageBitmap.imageResource(R.drawable.sprite_mine)
    val shield = ImageBitmap.imageResource(R.drawable.sprite_shield_tech)
    val fridge = ImageBitmap.imageResource(R.drawable.sprite_tech_fridge)
    val talisman = ImageBitmap.imageResource(R.drawable.sprite_talisman_tech)
    val atm = ImageBitmap.imageResource(R.drawable.sprite_tech_atm)
    val trapNet = ImageBitmap.imageResource(R.drawable.sprite_tech_trap_net)
    val thorns = ImageBitmap.imageResource(R.drawable.sprite_tech_thorns)
    val guillotine = ImageBitmap.imageResource(R.drawable.sprite_tech_guillotine)
    val watchTower = ImageBitmap.imageResource(R.drawable.sprite_tech_watch_tower)
    val accelerator = ImageBitmap.imageResource(R.drawable.sprite_tech_accelerator)
    val holyWater = ImageBitmap.imageResource(R.drawable.sprite_tech_holy_water)
    val frostTurret = ImageBitmap.imageResource(R.drawable.sprite_tech_frost_turret)
    val teslaCoil = ImageBitmap.imageResource(R.drawable.sprite_tech_tesla_coil)
    val goldMagnet = ImageBitmap.imageResource(R.drawable.sprite_tech_gold_magnet)
    val empJammer = ImageBitmap.imageResource(R.drawable.sprite_tech_emp_jammer)
    val barbedMine = ImageBitmap.imageResource(R.drawable.sprite_tech_barbed_mine)

    return remember(ghost, ghostAttack, s0, s1, s2, bed, doorWood, doorIron, turret) {
        val survivorIdles = listOf(s0, s1, s2)
        DormSpriteAtlas(
            ghost = ghost,
            ghostAttack = ghostAttack,
            survivors = survivorIdles,
            survivorFrames = listOf(
                SurvivorSpriteFrames(idle = s0, stepLeft = s0L, stepRight = s0R),
                SurvivorSpriteFrames(idle = s1, stepLeft = s1L, stepRight = s1R),
                SurvivorSpriteFrames(idle = s2, stepLeft = s2L, stepRight = s2R)
            ),
            bed = bed,
            doorWood = doorWood,
            doorIron = doorIron,
            turret = turret,
            console = console,
            repair = repair,
            mine = mine,
            techSprites = mapOf(
                BuildingType.ENERGY_SHIELD to shield,
                BuildingType.FRIDGE to fridge,
                BuildingType.TALISMAN_LAUNCHER to talisman,
                BuildingType.ATM to atm,
                BuildingType.TRAP_NET to trapNet,
                BuildingType.THORNS to thorns,
                BuildingType.GUILLOTINE to guillotine,
                BuildingType.WATCH_TOWER to watchTower,
                BuildingType.PARTICLE_ACCELERATOR to accelerator,
                BuildingType.HOLY_WATER to holyWater,
                BuildingType.FROST_TURRET to frostTurret,
                BuildingType.TESLA_COIL to teslaCoil,
                BuildingType.GOLD_MAGNET to goldMagnet,
                BuildingType.EMP_JAMMER to empJammer,
                BuildingType.BARBED_MINE to barbedMine
            )
        )
    }
}

private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
}

private fun DrawScope.drawSpriteAt(
    bmp: ImageBitmap,
    centerX: Float,
    centerY: Float,
    sizePx: Float,
    angleDeg: Float = 0f,
    alpha: Float = 1f,
    flipX: Boolean = false,
    scaleX: Float = 1f,
    scaleY: Float = 1f,
    pivotYFraction: Float = 0.5f
) {
    val half = sizePx / 2f
    val dstOffset = IntOffset((centerX - half).roundToInt(), (centerY - half).roundToInt())
    val dstSize = IntSize(sizePx.roundToInt().coerceAtLeast(1), sizePx.roundToInt().coerceAtLeast(1))
    if (angleDeg != 0f || flipX || scaleX != 1f || scaleY != 1f) {
        val pivot = Offset(centerX, centerY - half + sizePx * pivotYFraction)
        val effScaleX = if (flipX) -scaleX else scaleX
        withTransform({
            // Canvas concatenation applies the local tilt before the horizontal mirror.
            if (effScaleX != 1f || scaleY != 1f) scale(scaleX = effScaleX, scaleY = scaleY, pivot = pivot)
            if (angleDeg != 0f) rotate(degrees = angleDeg, pivot = pivot)
        }) {
            drawImage(image = bmp, dstOffset = dstOffset, dstSize = dstSize, alpha = alpha)
        }
    } else {
        drawImage(image = bmp, dstOffset = dstOffset, dstSize = dstSize, alpha = alpha)
    }
}

fun doorScreenCenter(door: DoorState, camera: CameraController): Offset {
    val tile = camera.tilePx
    val ox = camera.offsetX
    val oy = camera.offsetY
    return when (door.doorSide) {
        DoorSide.LEFT -> Offset(ox + door.insidePos.x * tile, oy + (door.insidePos.y + 0.5f) * tile)
        DoorSide.RIGHT -> Offset(ox + (door.insidePos.x + 1) * tile, oy + (door.insidePos.y + 0.5f) * tile)
        DoorSide.TOP -> Offset(ox + (door.insidePos.x + 0.5f) * tile, oy + door.insidePos.y * tile)
        DoorSide.BOTTOM -> Offset(ox + (door.insidePos.x + 0.5f) * tile, oy + (door.insidePos.y + 1) * tile)
    }
}

private val rangeDashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

/**
 * 60fps 全地图顶视角 Canvas 渲染器。
 */
fun DrawScope.renderDormWorld(
    state: GameState,
    camera: CameraController,
    atlas: DormSpriteAtlas,
    selectedTile: GridPos?,
    animTimeSec: Float,
    previewRangeCenter: GridPos? = null,
    previewRangeTiles: Float = 0f,
    watchedSurvivorId: Int? = null,
    energyCostMult: Float = 1f
) {
    val tile = camera.tilePx
    val ox = camera.offsetX
    val oy = camera.offsetY
    val player = state.player()
    val playerRoomId = player?.roomId
    val watchedRoomId = if (state.isSpectatorMode) {
        state.survivors.firstOrNull { it.id == watchedSurvivorId }?.roomId
    } else {
        playerRoomId
    }

    // 1. 仅绘制可见区域内的走廊/外墙网格（避免全图 1500+ 格无谓绘制）
    val bounds = camera.visibleTileBounds()
    val minX = (bounds[0].toInt() - 1).coerceIn(0, state.mapWidth - 1)
    val minY = (bounds[1].toInt() - 1).coerceIn(0, state.mapHeight - 1)
    val maxX = ((bounds[0] + bounds[2]).toInt() + 2).coerceIn(0, state.mapWidth - 1)
    val maxY = ((bounds[1] + bounds[3]).toInt() + 2).coerceIn(0, state.mapHeight - 1)

    for (gx in minX..maxX) {
        for (gy in minY..maxY) {
            val t = state.tiles[gx][gy]
            val px = ox + gx * tile
            val py = oy + gy * tile
            when (t) {
                TileType.WALL -> {
                    drawRect(DormTokens.WallSide, Offset(px, py), Size(tile + 0.8f, tile + 0.8f))
                    drawRect(DormTokens.WallTop, Offset(px + 2f, py + 2f), Size(tile - 4f, tile * 0.72f))
                }
                TileType.CORRIDOR, TileType.GHOST_SPAWN -> {
                    val c = if ((gx + gy) % 2 == 0) DormTokens.CorridorTileDark else DormTokens.CorridorTileLight
                    drawRect(c, Offset(px, py), Size(tile + 0.8f, tile + 0.8f))
                }
                else -> Unit
            }
        }
    }

    // 2. 顶部猛鬼刷新/回血祭坛法阵（仅在视口范围内绘制）
    val altarX = ox + (state.ghostSpawnPos.x + 0.5f) * tile
    val altarY = oy + (state.ghostSpawnPos.y + 0.5f) * tile
    val pulse = 0.85f + 0.15f * sin(animTimeSec * 3.2f)
    val altarRadius = tile * 1.9f * pulse
    if (altarX + altarRadius >= 0f && altarX - altarRadius <= size.width &&
        altarY + altarRadius >= 0f && altarY - altarRadius <= size.height
    ) {
        drawCircle(
            brush = Brush.radialGradient(
                altarGlowColors,
                center = Offset(altarX, altarY),
                radius = altarRadius
            ),
            radius = altarRadius,
            center = Offset(altarX, altarY)
        )
        drawCircle(
            color = DormTokens.DangerCrimson.copy(alpha = 0.75f),
            radius = tile * 0.9f,
            center = Offset(altarX, altarY),
            style = Stroke(width = (tile * 0.06f).coerceAtLeast(2f))
        )
    }

    // 3. 逐间视口裁剪绘制 16 间异形多联骨牌宿舍
    for (room in state.rooms) {
        if (room.maxX < minX || room.minX > maxX || room.maxY < minY || room.minY > maxY) continue
        renderIrregularRoom(
            room = room,
            state = state,
            ox = ox,
            oy = oy,
            tile = tile,
            atlas = atlas,
            isPlayerRoom = room.id == watchedRoomId,
            animTimeSec = animTimeSec,
            energyCostMult = energyCostMult
        )
    }

    // 4. 选中格高亮提示（玩家房间空地绿色可建提示 / 选中黄框 / 炮台射程预览圈）
    val pRoom = state.roomById(playerRoomId)
    if (pRoom != null && player?.isAlive == true && player.isSleeping) {
        for (pos in pRoom.floorTiles) {
            if (pos == pRoom.bedPos || pos == pRoom.door.insidePos || pRoom.buildingAt(pos) != null) continue
            val ex = ox + pos.x * tile
            val ey = oy + pos.y * tile
            drawRoundRect(
                color = DormTokens.SafeGreen.copy(alpha = 0.14f),
                topLeft = Offset(ex + 3f, ey + 3f),
                size = Size(tile - 6f, tile - 6f),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
    if (previewRangeCenter != null && previewRangeTiles > 0f) {
        val rCx = ox + (previewRangeCenter.x + 0.5f) * tile
        val rCy = oy + (previewRangeCenter.y + 0.5f) * tile
        val rPx = previewRangeTiles * tile
        drawCircle(
            color = DormTokens.EnergyCyan.copy(alpha = 0.10f),
            radius = rPx,
            center = Offset(rCx, rCy)
        )
        drawCircle(
            color = DormTokens.EnergyCyan.copy(alpha = 0.72f),
            radius = rPx,
            center = Offset(rCx, rCy),
            style = Stroke(width = 3f, pathEffect = rangeDashEffect)
        )
    }
    if (selectedTile != null) {
        val sx = ox + selectedTile.x * tile
        val sy = oy + selectedTile.y * tile
        drawRoundRect(
            color = DormTokens.GoldYellow,
            topLeft = Offset(sx + 2f, sy + 2f),
            size = Size(tile - 4f, tile - 4f),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = (tile * 0.07f).coerceAtLeast(3f))
        )
    }

    if (state.isGhostPlayerMode) renderGhostTarget(state, camera)

    // 4.5 地面脚步轻尘（绘制在走廊角色脚下）
    for (ef in state.effects) {
        if (ef.type != VisualEffectType.FOOTSTEP_DUST) continue
        val t = (ef.life / ef.maxLife).coerceIn(0f, 1f)
        val ex = ox + ef.x * tile
        val ey = oy + ef.y * tile
        val r = ef.radius * tile * (0.45f + (1f - t) * 0.75f)
        drawOval(
            color = Color(ef.colorHex).copy(alpha = t * 0.34f),
            topLeft = Offset(ex - r, ey - r * 0.55f),
            size = Size(r * 2f, r * 1.1f)
        )
    }

    // 5. 走廊中的非入睡舍友 / 玩家（四帧迈步循环、脚底支点微摆与贴地重心微沉）
    for (s in state.survivors) {
        if (!s.isAlive || s.isSleeping) continue
        val sx = ox + s.x * tile
        val sy = oy + s.y * tile
        val frames = atlas.survivorFrames[s.avatarIndex.coerceIn(0, atlas.survivorFrames.lastIndex)]
        val strideSin = sin(s.walkPhase)
        val blend = s.walkBlend.coerceIn(0f, 1f)
        val bmp = when {
            blend <= 0.15f -> frames.idle
            strideSin > 0.28f -> frames.stepLeft
            strideSin < -0.28f -> frames.stepRight
            else -> frames.idle
        }
        val settleY = (1f - abs(strideSin)) * tile * 0.016f * blend
        val tiltDeg = strideSin * 2.8f * blend
        val squash = cos(s.walkPhase * 2f) * 0.020f * blend
        val scaleX = 1f + squash
        val scaleY = 1f - squash
        val shadowOffsetX = strideSin * tile * 0.025f * blend
        val shadowScale = 1f - 0.04f * abs(strideSin) * blend

        // 脚底地面阴影 + 角色指示圈
        drawOval(
            color = Color(0x66000000),
            topLeft = Offset(sx - tile * 0.28f * shadowScale + shadowOffsetX, sy + tile * 0.20f),
            size = Size(tile * 0.56f * shadowScale, tile * 0.17f * shadowScale)
        )
        drawCircle(
            color = Color(s.colorHex).copy(alpha = if (s.isPlayer) 0.70f else 0.45f),
            radius = tile * 0.30f,
            center = Offset(sx, sy + tile * 0.22f),
            style = Stroke(width = if (s.isPlayer) 3.5f else 2.5f)
        )
        drawSpriteAt(
            bmp = bmp,
            centerX = sx,
            centerY = sy - tile * 0.08f + settleY,
            sizePx = tile * 1.04f,
            angleDeg = tiltDeg,
            flipX = s.facingLeft,
            scaleX = scaleX,
            scaleY = scaleY,
            pivotYFraction = 0.90f
        )
        if (s.isPlayer) {
            drawCanvasLabel("我", sx, sy - tile * 0.64f, tile * 0.24f, 0xFF4ADE80.toInt())
        }
    }

    // 6. 猛鬼（猎梦者）本体、狂暴/回血/眩晕状态与血条经验条
    val g = state.ghost
    if (g.state != GhostState.DEAD && (state.phase == GamePhase.PLAYING || g.state != GhostState.WAITING)) {
        val gx = ox + g.x * tile
        val gy = oy + g.y * tile
        val floatY = gy + sin(g.animPhase) * (tile * 0.06f)
        val pose = GhostAttackAnimator.computePose(g)
        val drawX = gx + pose.offsetXTiles * tile
        val drawY = floatY + pose.offsetYTiles * tile

        if (g.isRaging || state.isGhostPlayerMode && g.state != GhostState.HEALING) {
            val glow = if (g.isRaging) Color(0x99FF1744) else DormTokens.DangerCrimson.copy(alpha = 0.46f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow, Color.Transparent),
                    center = Offset(gx, floatY),
                    radius = tile * 1.45f
                ),
                radius = tile * 1.45f,
                center = Offset(gx, floatY)
            )
        } else if (g.state == GhostState.HEALING) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0x774ADE80), Color.Transparent),
                    center = Offset(gx, floatY),
                    radius = tile * 1.35f
                ),
                radius = tile * 1.35f,
                center = Offset(gx, floatY)
            )
        }

        if (pose.slashGlowAlpha > 0f) {
            val center = Offset(drawX, drawY)
            val radius = tile * 0.92f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFF1744).copy(alpha = pose.slashGlowAlpha), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        drawSpriteAt(
            if (pose.useAttackSprite) atlas.ghostAttack else atlas.ghost,
            drawX,
            drawY,
            tile * 1.42f,
            angleDeg = pose.forwardTiltDeg,
            flipX = g.facingLeft,
            scaleX = pose.scaleX,
            scaleY = pose.scaleY
        )

        if (g.frostSlowTimer > 0f) {
            drawCircle(Color(0xFF38BDF8).copy(alpha = 0.72f), tile * 0.76f, Offset(gx, floatY), style = Stroke(width = 4f))
        }
        if (g.hitFlashTimer > 0f) {
            drawCircle(Color.White.copy(alpha = 0.35f), tile * 0.64f, Offset(gx, floatY))
        }
        if (g.rootTimer > 0f) {
            drawCircle(DormTokens.SafeGreen, tile * 0.72f, Offset(gx, floatY), style = Stroke(width = 4f))
        }
        if (g.stunTimer > 0f) {
            drawCircle(DormTokens.GoldYellow, tile * 0.72f, Offset(gx, floatY), style = Stroke(width = 4f))
        }

        // 血条与等级标签
        val barW = tile * 1.45f
        val barH = (tile * 0.14f).coerceAtLeast(7f)
        val barX = gx - barW / 2f
        val barY = floatY - tile * 0.90f
        drawRect(Color(0xCC000000), Offset(barX - 1f, barY - 1f), Size(barW + 2f, barH + 5f))
        drawRect(DormTokens.DangerCrimson, Offset(barX, barY), Size(barW * g.hpRatio, barH))
        drawRect(DormTokens.GhostPurple, Offset(barX, barY + barH + 1f), Size(barW * g.xpRatio, 3f))
        val name = if (state.isGhostPlayerMode) "我 · Lv.${g.level}" else "Lv.${g.level}"
        drawCanvasLabel(name, gx, barY - 4f, tile * 0.24f, 0xFFFFD54F.toInt())
    }

    // 7. 炮弹飞行轨迹
    for (p in state.projectiles) {
        val px = ox + p.x * tile
        val py = oy + p.y * tile
        val fx = ox + p.fromX * tile
        val fy = oy + p.fromY * tile
        val tailX = px - (px - fx) * 0.18f
        val tailY = py - (py - fy) * 0.18f
        val pColor = Color(p.colorHex)
        drawLine(pColor.copy(alpha = 0.55f), Offset(tailX, tailY), Offset(px, py), strokeWidth = 4f, cap = StrokeCap.Round)
        drawCircle(pColor, radius = p.radius * tile, center = Offset(px, py))
    }

    // 8. 特效（震撼波、维修光束、符咒、斩杀、升级环）
    for (ef in state.effects) {
        val t = (ef.life / ef.maxLife).coerceIn(0f, 1f)
        val ex = ox + ef.x * tile
        val ey = oy + ef.y * tile
        val eColor = Color(ef.colorHex)
        when (ef.type) {
            VisualEffectType.REPAIR_BEAM, VisualEffectType.TESLA_ARC -> {
                drawLine(
                    eColor.copy(alpha = t * 0.92f),
                    Offset(ex, ey),
                    Offset(ox + ef.targetX * tile, oy + ef.targetY * tile),
                    strokeWidth = if (ef.type == VisualEffectType.TESLA_ARC) 5f else 3.5f,
                    cap = StrokeCap.Round
                )
            }
            VisualEffectType.SHOCK_WAVE, VisualEffectType.LEVEL_UP_RING, VisualEffectType.MINE_BLAST, VisualEffectType.HOLY_HEAL -> {
                val r = ef.radius * tile * (1.15f - t * 0.7f)
                drawCircle(eColor.copy(alpha = t * 0.85f), r, Offset(ex, ey), style = Stroke(width = 4.5f))
            }
            VisualEffectType.GUILLOTINE_SLASH -> {
                val r = ef.radius * tile * (0.45f + (1f - t) * 0.55f)
                drawLine(eColor.copy(alpha = t * 0.95f), Offset(ex - r, ey - r), Offset(ex + r, ey + r), strokeWidth = 6f, cap = StrokeCap.Round)
                drawLine(eColor.copy(alpha = t * 0.95f), Offset(ex + r, ey - r), Offset(ex - r, ey + r), strokeWidth = 6f, cap = StrokeCap.Round)
            }
            VisualEffectType.GHOST_CLAW_SLASH -> {
                val span = ef.radius * tile
                val direction = if (ef.targetX < ef.x) -1f else 1f
                val tear = (0.30f + (1f - t) * 1.65f).coerceAtMost(1f)
                val outer = eColor.copy(alpha = t * 0.95f)
                val core = lerp(eColor, Color.White, 0.72f).copy(alpha = t * 0.9f)
                for (i in -1..1) {
                    val shift = i * span * 0.24f
                    val start = Offset(ex + direction * (-span * 0.43f + shift * 0.35f), ey - span * 0.46f + shift)
                    val end = start + Offset(direction * span * 0.86f, span * 0.92f) * tear
                    val width = (span * if (i == 0) 0.10f else 0.07f).coerceAtLeast(2f)
                    drawLine(outer, start, end, strokeWidth = width, cap = StrokeCap.Round)
                    drawLine(core, start, end, strokeWidth = width * 0.42f, cap = StrokeCap.Round)
                }
            }
            VisualEffectType.TRAP_NET -> {
                val r = ef.radius * tile * 0.65f
                drawCircle(eColor.copy(alpha = (t * 0.7f).coerceAtLeast(0.35f)), r, Offset(ex, ey), style = Stroke(width = 3f))
                for (i in -1..1) {
                    val off = i * r * 0.45f
                    drawLine(eColor.copy(alpha = 0.65f), Offset(ex - r * 0.8f, ey + off), Offset(ex + r * 0.8f, ey + off), strokeWidth = 2f)
                    drawLine(eColor.copy(alpha = 0.65f), Offset(ex + off, ey - r * 0.8f), Offset(ex + off, ey + r * 0.8f), strokeWidth = 2f)
                }
            }
            VisualEffectType.TALISMAN_CHARM -> {
                val r = ef.radius * tile * (0.55f + (1f - t) * 0.35f)
                drawCircle(eColor.copy(alpha = t * 0.75f), r, Offset(ex, ey), style = Stroke(width = 3.5f))
                withTransform({ rotate(degrees = (1f - t) * 140f, pivot = Offset(ex, ey)) }) {
                    val s = r * 0.65f
                    drawRect(eColor.copy(alpha = t * 0.85f), Offset(ex - s / 2f, ey - s / 2f), Size(s, s), style = Stroke(width = 3f))
                }
            }
            VisualEffectType.SHIELD_BURST -> {
                val r1 = ef.radius * tile * (1.05f - t * 0.5f)
                val r2 = r1 * 0.72f
                drawCircle(eColor.copy(alpha = t * 0.85f), r1, Offset(ex, ey), style = Stroke(width = 4f))
                drawCircle(eColor.copy(alpha = t * 0.65f), r2, Offset(ex, ey), style = Stroke(width = 2.5f))
            }
            VisualEffectType.HIT_SPARK -> {
                val r = ef.radius * tile * (0.35f + (1f - t) * 0.55f)
                drawLine(eColor.copy(alpha = t * 0.9f), Offset(ex - r, ey), Offset(ex + r, ey), strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(eColor.copy(alpha = t * 0.9f), Offset(ex, ey - r), Offset(ex, ey + r), strokeWidth = 3f, cap = StrokeCap.Round)
            }
            VisualEffectType.FOOTSTEP_DUST -> Unit
        }
    }

    // 9. 漂浮伤害与金币/电力跳字
    for (ft in state.floatingTexts) {
        val alpha = (ft.life / ft.maxLife).coerceIn(0f, 1f)
        val fx = ox + ft.x * tile
        val fy = oy + ft.y * tile
        val baseColor = ft.colorHex.toInt()
        val withAlpha = (baseColor and 0x00FFFFFF) or ((alpha * 255).toInt() shl 24)
        drawCanvasLabel(ft.text, fx, fy, tile * 0.25f, withAlpha)
    }

    // 10. 玩家门受击时的屏幕边缘危险红光暗角
    val pDoor = pRoom?.door
    if (state.isGhostPlayerMode || pDoor != null && pDoor.underAttackTimer > 0f) {
        val pulseAlpha = if (state.isGhostPlayerMode) 0.14f + (1f - g.hpRatio) * 0.26f
        else 0.22f + 0.12f * sin(animTimeSec * 8f)
        drawRect(
            brush = Brush.radialGradient(
                listOf(Color.Transparent, Color(0xFFFF1744).copy(alpha = pulseAlpha)),
                center = center,
                radius = size.maxDimension * 0.65f
            ),
            size = size
        )
    }
}

private fun DrawScope.renderGhostTarget(state: GameState, camera: CameraController) {
    val g = state.ghost
    val tile = camera.tilePx
    val ox = camera.offsetX
    val oy = camera.offsetY
    val lineWidth = (tile * 0.045f).coerceAtLeast(2f)
    if (g.path.isNotEmpty()) {
        val path = Path().apply {
            moveTo(ox + g.x * tile, oy + g.y * tile)
            for (pos in g.path) lineTo(ox + (pos.x + 0.5f) * tile, oy + (pos.y + 0.5f) * tile)
        }
        drawPath(path, DormTokens.GhostAccent.copy(alpha = 0.52f), style = Stroke(lineWidth, pathEffect = rangeDashEffect))
    }
    val target = state.roomById(g.targetRoomId) ?: return
    val door = doorScreenCenter(target.door, camera)
    val half = tile * 0.66f
    val topLeft = door - Offset(half, half)
    val boxSize = Size(half * 2f, half * 2f)
    val radius = CornerRadius(tile * 0.23f)
    drawRoundRect(DormTokens.DangerCrimson.copy(alpha = 0.12f), topLeft, boxSize, radius)
    drawRoundRect(
        DormTokens.DangerCrimson,
        topLeft,
        boxSize,
        radius,
        style = Stroke(lineWidth, pathEffect = rangeDashEffect)
    )
}

private fun DrawScope.renderIrregularRoom(
    room: RoomState,
    state: GameState,
    ox: Float,
    oy: Float,
    tile: Float,
    atlas: DormSpriteAtlas,
    isPlayerRoom: Boolean,
    animTimeSec: Float,
    energyCostMult: Float = 1f
) {
    val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
    val isDead = owner != null && !owner.isAlive

    // 1. 仅绘制属于该多联骨牌房间的地板格子
    for (pos in room.floorTiles) {
        val left = ox + pos.x * tile
        val top = oy + pos.y * tile
        val baseColor = when {
            isDead -> Color(0xFF2B171D)
            (pos.x + pos.y) % 2 == 0 -> DormTokens.RoomWoodDark
            else -> DormTokens.RoomWoodLight
        }
        drawRect(baseColor, Offset(left, top), Size(tile + 0.8f, tile + 0.8f))
        if (isPlayerRoom && !isDead) {
            drawRect(DormTokens.SafeGreen.copy(alpha = 0.08f), Offset(left, top), Size(tile, tile))
        }
    }

    // 2. 使用预计算的静态墙体线段（零堆分配）
    val door = room.door
    val wallOuter = (tile * 0.14f).coerceAtLeast(6f)
    val wallInner = (tile * 0.07f).coerceAtLeast(3f)
    for (seg in room.wallSegments) {
        val sx1 = ox + seg.x1 * tile
        val sy1 = oy + seg.y1 * tile
        val sx2 = ox + seg.x2 * tile
        val sy2 = oy + seg.y2 * tile
        val isHoriz = seg.y1 == seg.y2
        if (isHoriz) {
            drawLine(DormTokens.WallSide, Offset(sx1 - 2f, sy1), Offset(sx2 + 2f, sy2), strokeWidth = wallOuter)
            drawLine(DormTokens.WallTop, Offset(sx1 - 1f, sy1), Offset(sx2 + 1f, sy2), strokeWidth = wallInner)
        } else {
            drawLine(DormTokens.WallSide, Offset(sx1, sy1 - 2f), Offset(sx2, sy2 + 2f), strokeWidth = wallOuter)
            drawLine(DormTokens.WallTop, Offset(sx1, sy1 - 1f), Offset(sx2, sy2 + 1f), strokeWidth = wallInner)
        }
    }

    // 3. 床位 + 盖被入睡角色 + Zzz 呼吸动效 + 等级标签 + 可升级金色箭头提示
    val bedCx = ox + (room.bedPos.x + 0.5f) * tile
    val bedCy = oy + (room.bedPos.y + 0.5f) * tile
    if (room.bedLevel >= 7 && !isDead) {
        drawCircle(
            color = DormTokens.GoldYellow.copy(alpha = 0.22f),
            radius = tile * 0.54f,
            center = Offset(bedCx, bedCy)
        )
    }
    drawSpriteAt(atlas.bed, bedCx, bedCy, tile * 0.98f, alpha = if (isDead) 0.45f else 1f)
    if (owner != null && owner.isAlive && owner.isSleeping) {
        val avatarBmp = atlas.survivors[owner.avatarIndex.coerceIn(0, atlas.survivors.lastIndex)]
        drawSpriteAt(avatarBmp, bedCx, bedCy - tile * 0.14f, tile * 0.64f)
        // 被子覆盖效果（表现真正“躺平睡觉”）
        val quiltColor = Color(owner.colorHex).copy(alpha = 0.78f)
        drawRoundRect(
            color = quiltColor,
            topLeft = Offset(bedCx - tile * 0.27f, bedCy - tile * 0.02f),
            size = Size(tile * 0.54f, tile * 0.34f),
            cornerRadius = CornerRadius(tile * 0.09f, tile * 0.09f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.40f),
            topLeft = Offset(bedCx - tile * 0.25f, bedCy - tile * 0.02f),
            size = Size(tile * 0.50f, tile * 0.07f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        // 呼吸 Zzz 浮动提示
        val zPhase = (animTimeSec * 0.75f + room.id * 0.37f) % 1f
        val zAlpha = ((1f - zPhase) * 200).toInt().coerceIn(30, 210)
        val zColor = (zAlpha shl 24) or 0xA7F3D0
        drawCanvasLabel(
            if (zPhase < 0.5f) "z" else "Z",
            bedCx + tile * 0.26f,
            bedCy - tile * (0.28f + zPhase * 0.24f),
            tile * (0.16f + zPhase * 0.06f),
            zColor
        )
        drawCanvasLabel(
            if (room.bedLevel > 1) "L${room.bedLevel}" else room.label,
            bedCx,
            bedCy + tile * 0.46f,
            tile * 0.20f,
            if (isPlayerRoom) 0xFFFFD54F.toInt() else 0xFFE5E7EB.toInt()
        )
        if (isPlayerRoom && UpgradeAdvisor.checkBed(room, owner.coins, owner.energy).canUpgrade) {
            drawUpgradeBadge(bedCx + tile * 0.30f, bedCy - tile * 0.30f, tile, animTimeSec)
        }
    } else if (owner == null) {
        drawCanvasLabel(
            "${room.label}·${room.floorTiles.size - 2}格",
            bedCx,
            bedCy + tile * 0.44f,
            tile * 0.19f,
            0xFFA7A2C2.toInt()
        )
    }

    // 4. 房门建筑（玄关踏垫 + 实体门扇 + 钢制门柱 + 门内血条与可升级标识）
    val doorInsideX = ox + door.insidePos.x * tile
    val doorInsideY = oy + door.insidePos.y * tile
    val doorInsideCx = doorInsideX + tile * 0.5f
    val doorInsideCy = doorInsideY + tile * 0.5f
    drawRoundRect(
        color = if (isPlayerRoom) Color(0x284ADE80) else Color(0x22FFFFFF),
        topLeft = Offset(doorInsideX + tile * 0.08f, doorInsideY + tile * 0.08f),
        size = Size(tile * 0.84f, tile * 0.84f),
        cornerRadius = CornerRadius(tile * 0.14f, tile * 0.14f)
    )
    drawRoundRect(
        color = if (isPlayerRoom) DormTokens.SafeGreen.copy(alpha = 0.45f) else Color(0x38A7A2C2),
        topLeft = Offset(doorInsideX + tile * 0.08f, doorInsideY + tile * 0.08f),
        size = Size(tile * 0.84f, tile * 0.84f),
        cornerRadius = CornerRadius(tile * 0.14f, tile * 0.14f),
        style = Stroke(width = 2f)
    )

    if (!door.isBroken) {
        val shake = if (door.shakeTimer > 0f) sin(animTimeSec * 45f) * (tile * 0.06f) else 0f
        val doorCx = when (door.doorSide) {
            DoorSide.LEFT -> ox + door.insidePos.x * tile + shake
            DoorSide.RIGHT -> ox + (door.insidePos.x + 1) * tile + shake
            else -> ox + (door.insidePos.x + 0.5f) * tile + shake
        }
        val doorCy = when (door.doorSide) {
            DoorSide.TOP -> oy + door.insidePos.y * tile + shake
            DoorSide.BOTTOM -> oy + (door.insidePos.y + 1) * tile + shake
            else -> oy + (door.insidePos.y + 0.5f) * tile + shake
        }
        val isVertical = door.doorSide == DoorSide.LEFT || door.doorSide == DoorSide.RIGHT
        val doorDef = GameBalanceConfig.doorDef(door.level)
        val tierColor = Color(doorDef.tierColorHex)
        val postColor = Color(0xFF2D2842)
        val span = tile * 0.96f
        val thick = (tile * 0.34f).coerceAtLeast(16f)

        if (isVertical) {
            // 门框上下门柱 + 真实木门/铁门贴图 + 高阶等级光边
            drawRect(postColor, Offset(doorCx - thick * 0.60f, doorCy - span / 2f - 2f), Size(thick * 1.20f, tile * 0.14f))
            drawRect(postColor, Offset(doorCx - thick * 0.60f, doorCy + span / 2f - tile * 0.14f + 2f), Size(thick * 1.20f, tile * 0.14f))
            val doorBmp = if (door.level >= 4) atlas.doorIron else atlas.doorWood
            drawSpriteAt(doorBmp, doorCx, doorCy, tile * 0.92f)
            if (door.level >= 7) {
                drawRoundRect(
                    color = tierColor.copy(alpha = 0.78f),
                    topLeft = Offset(doorCx - thick / 2f, doorCy - span / 2f + tile * 0.06f),
                    size = Size(thick, span - tile * 0.12f),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 3f)
                )
            }
            if (door.hitFlashTimer > 0f) {
                drawRoundRect(
                    color = Color(0x88FF3B5C),
                    topLeft = Offset(doorCx - thick / 2f, doorCy - span / 2f + tile * 0.06f),
                    size = Size(thick, span - tile * 0.12f),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        } else {
            // 门框左右门柱 + 旋转90°门贴图 + 高阶等级光边
            drawRect(postColor, Offset(doorCx - span / 2f - 2f, doorCy - thick * 0.60f), Size(tile * 0.14f, thick * 1.20f))
            drawRect(postColor, Offset(doorCx + span / 2f - tile * 0.14f + 2f, doorCy - thick * 0.60f), Size(tile * 0.14f, thick * 1.20f))
            val doorBmp = if (door.level >= 4) atlas.doorIron else atlas.doorWood
            drawSpriteAt(doorBmp, doorCx, doorCy, tile * 0.92f, angleDeg = 90f)
            if (door.level >= 7) {
                drawRoundRect(
                    color = tierColor.copy(alpha = 0.78f),
                    topLeft = Offset(doorCx - span / 2f + tile * 0.06f, doorCy - thick / 2f),
                    size = Size(span - tile * 0.12f, thick),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 3f)
                )
            }
            if (door.hitFlashTimer > 0f) {
                drawRoundRect(
                    color = Color(0x88FF3B5C),
                    topLeft = Offset(doorCx - span / 2f + tile * 0.06f, doorCy - thick / 2f),
                    size = Size(span - tile * 0.12f, thick),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }

        // 门血条与等级标签（紧凑居中贴合门内侧玄关格，绝不溢出邻格）
        if (door.isClosed) {
            val barW = tile * 0.72f
            val barH = (tile * 0.09f).coerceAtLeast(5f)
            val bx = doorInsideCx - barW / 2f
            val by = doorInsideCy - tile * 0.14f
            drawRect(Color(0xCC000000), Offset(bx - 1f, by - 1f), Size(barW + 2f, barH + 2f))
            val hpColor = when {
                door.shieldTimer > 0f -> DormTokens.ShieldCyan
                door.hpRatio > 0.5f -> DormTokens.SafeGreen
                door.hpRatio > 0.25f -> DormTokens.WarningAmber
                else -> DormTokens.DangerCrimson
            }
            drawRect(hpColor, Offset(bx, by), Size(barW * door.hpRatio, barH))
            if (door.shieldTimer > 0f) {
                drawCircle(
                    color = DormTokens.ShieldCyan.copy(alpha = 0.72f),
                    radius = tile * 0.58f,
                    center = Offset(doorCx, doorCy),
                    style = Stroke(width = 4f)
                )
            }
            drawCanvasLabel("门L${door.level}", doorInsideCx, doorInsideCy + tile * 0.22f, tile * 0.19f, 0xFFF5F3FF.toInt())

            if (isPlayerRoom && owner != null && owner.isAlive &&
                UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy).canUpgrade
            ) {
                drawUpgradeBadge(doorInsideCx + tile * 0.26f, doorInsideCy - tile * 0.28f, tile, animTimeSec)
            }
        }
    }

    // 5. 室内已建建筑
    for (b in room.buildings) {
        renderBuilding(b, room, owner, isPlayerRoom, energyCostMult, animTimeSec, ox, oy, tile, atlas)
    }
}

private fun DrawScope.drawUpgradeBadge(cx: Float, cy: Float, tile: Float, animTimeSec: Float) {
    val pulse = 0.92f + 0.12f * sin(animTimeSec * 5.5f)
    val r = (tile * 0.14f).coerceAtLeast(8f) * pulse
    drawCircle(Color(0xFF4ADE80), radius = r, center = Offset(cx, cy))
    drawCircle(Color(0xFF062511), radius = r, center = Offset(cx, cy), style = Stroke(width = 2f))
    drawCanvasLabel("⬆", cx, cy + r * 0.42f, r * 1.15f, 0xFF062511.toInt())
}

private fun DrawScope.renderBuilding(
    b: BuildingInstance,
    room: RoomState,
    owner: SurvivorState?,
    isPlayerRoom: Boolean,
    energyCostMult: Float,
    animTimeSec: Float,
    ox: Float,
    oy: Float,
    tile: Float,
    atlas: DormSpriteAtlas
) {
    val cx = ox + (b.gridX + 0.5f) * tile
    val cy = oy + (b.gridY + 0.5f) * tile
    val alpha = if (b.disabledTimer > 0f) 0.4f else 1f

    when (b.type) {
        BuildingType.TURRET -> {
            val tierRim = when {
                b.level >= 12 -> DormTokens.GoldYellow
                b.level >= 9 -> DormTokens.GhostPurple
                b.level >= 5 -> DormTokens.EnergyCyan
                else -> DormTokens.SafeGreen
            }
            drawCircle(Color(0x880B0914), radius = tile * 0.42f, center = Offset(cx, cy))
            drawCircle(tierRim.copy(alpha = 0.62f * alpha), radius = tile * 0.42f, center = Offset(cx, cy), style = Stroke(width = 2.5f))
            val angleDeg = Math.toDegrees(b.angleRad.toDouble()).toFloat()
            drawSpriteAt(atlas.turret, cx, cy, tile * 0.86f, angleDeg = angleDeg, alpha = alpha)
        }
        BuildingType.GAME_CONSOLE -> {
            drawCircle(Color(0x660B0914), radius = tile * 0.41f, center = Offset(cx, cy))
            drawSpriteAt(atlas.console, cx, cy, tile * 0.88f, alpha = alpha)
        }
        BuildingType.REPAIR_STATION -> {
            drawCircle(Color(0x660B0914), radius = tile * 0.41f, center = Offset(cx, cy))
            drawSpriteAt(atlas.repair, cx, cy, tile * 0.86f, alpha = alpha)
        }
        BuildingType.COPPER_MINE -> {
            drawCircle(Color(0x660B0914), radius = tile * 0.41f, center = Offset(cx, cy))
            drawSpriteAt(atlas.mine, cx, cy, tile * 0.88f, alpha = alpha)
        }
        else -> {
            val techBmp = atlas.techSprites[b.type]
            if (techBmp != null) {
                drawSpriteAt(techBmp, cx, cy, tile * 0.92f, alpha = alpha)
            } else {
                val badgeAccent = techBadgeColor(b.type)
                drawTechBadge(cx, cy, tile, badgeAccent, b.type.iconSymbol)
            }
        }
    }

    if (b.type.maxLevel > 1 && b.level > 1) {
        drawCanvasLabel("L${b.level}", cx, cy + tile * 0.44f, tile * 0.19f, 0xFFFFD54F.toInt())
    }
    if (b.disabledTimer > 0f) {
        drawCanvasLabel("⚡", cx, cy - tile * 0.2f, tile * 0.22f, 0xFF9C4DFF.toInt())
    }
    if (isPlayerRoom && owner != null && owner.isAlive && b.type.maxLevel > 1 &&
        UpgradeAdvisor.checkBuilding(room, b, owner.coins, owner.energy, energyCostMult).canUpgrade
    ) {
        drawUpgradeBadge(cx + tile * 0.30f, cy - tile * 0.30f, tile, animTimeSec)
    }
}

private fun techBadgeColor(type: BuildingType): Long = when (type) {
    BuildingType.FRIDGE, BuildingType.FROST_TURRET -> 0xFF38BDF8L
    BuildingType.ATM, BuildingType.GOLD_MAGNET -> 0xFFFACC15L
    BuildingType.TRAP_NET -> 0xFF4ADE80L
    BuildingType.THORNS, BuildingType.BARBED_MINE -> 0xFFFB7185L
    BuildingType.GUILLOTINE -> 0xFFEF4444L
    BuildingType.WATCH_TOWER -> 0xFFA78BFAL
    BuildingType.PARTICLE_ACCELERATOR, BuildingType.TESLA_COIL -> 0xFF22D3EEL
    BuildingType.HOLY_WATER -> 0xFF60A5FAL
    BuildingType.EMP_JAMMER -> 0xFFF59E0BL
    else -> 0xFF22D3EEL
}

private fun DrawScope.drawTechBadge(
    cx: Float,
    cy: Float,
    tile: Float,
    accentHex: Long,
    shortChar: String
) {
    val accent = Color(accentHex)
    val box = tile * 0.72f
    drawRoundRect(
        color = Color(0xFF1A1728),
        topLeft = Offset(cx - box / 2f, cy - box / 2f),
        size = Size(box, box),
        cornerRadius = CornerRadius(tile * 0.16f, tile * 0.16f)
    )
    drawRoundRect(
        color = accent,
        topLeft = Offset(cx - box / 2f, cy - box / 2f),
        size = Size(box, box),
        cornerRadius = CornerRadius(tile * 0.16f, tile * 0.16f),
        style = Stroke(width = 3f)
    )
    drawCanvasLabel(shortChar, cx, cy + tile * 0.10f, tile * 0.30f, accentHex.toInt())
}

private fun DrawScope.drawCanvasLabel(
    text: String,
    cx: Float,
    baselineY: Float,
    textSizePx: Float,
    argbColor: Int
) {
    val canvas = drawContext.canvas.nativeCanvas
    labelPaint.textSize = textSizePx.coerceAtLeast(16f)
    labelPaint.color = 0xCC090612.toInt()
    canvas.drawText(text, cx + 1.5f, baselineY + 1.5f, labelPaint)
    labelPaint.color = argbColor
    canvas.drawText(text, cx, baselineY, labelPaint)
}

fun buildingCostLabel(type: BuildingType, level: Int = 1, energyMult: Float = 1f): String {
    val (c, e) = GameBalanceConfig.buildCost(type, level, energyMult)
    return when {
        c > 0 && e > 0 -> "${c}🪙+${e}⚡"
        e > 0 -> "${e}⚡"
        else -> "${c}🪙"
    }
}
