package com.mgss.haunteddorm.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mgss.haunteddorm.ui.gl3d.Camera3DController
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.ceil
import kotlin.math.hypot

@Composable
internal fun DockIconTile(
    @DrawableRes iconRes: Int,
    contentDesc: String,
    badge: String?,
    bgColor: Color,
    borderColor: Color,
    badgeColor: Color = DormTokens.TextPrimary,
    enabled: Boolean = true,
    width: Dp = 56.dp,
    height: Dp = 60.dp,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(width)
            .height(height)
            .clickable(enabled = enabled, onClick = onClick),
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.3.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = contentDesc,
                alpha = if (enabled) 1f else 0.45f,
                modifier = Modifier.size(32.dp)
            )
            if (badge != null) {
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
        }
    }
}

@Composable
internal fun LiveGameHudBar(
    tick: Int,
    state: GameState,
    watchedSurvivorId: Int?,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    if (state.isGhostPlayerMode) {
        GhostHudBar(tick, state, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
        return
    }
    val player = state.player()
    val displaySurvivor = player
        ?: state.survivors.firstOrNull { it.id == watchedSurvivorId }
        ?: state.survivors.firstOrNull { it.isAlive }
        ?: state.survivors.first()
    val timerText = if (state.phase == GamePhase.COUNTDOWN) {
        "${state.countdownRemaining.toInt()}s"
    } else {
        val remain = (state.survivalLimitSeconds - state.elapsedSeconds).coerceAtLeast(0f).toInt()
        "%02d:%02d".format(remain / 60, remain % 60)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.icon_hud_coin),
                        contentDescription = "金币",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${displaySurvivor.coins.toInt()}", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" +${displaySurvivor.coinRate.toInt()}", color = DormTokens.GoldYellow.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.icon_hud_energy),
                        contentDescription = "电力",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("${displaySurvivor.energy.toInt()}", color = DormTokens.EnergyCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" +${displaySurvivor.energyRate.toInt()}", color = DormTokens.EnergyCyan.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Text(
                    text = if (state.isSpectatorMode) "👁 ${displaySurvivor.name.take(4)} · ${state.aliveSurvivorsCount()}/${state.survivors.size}" else "👤 ${state.aliveSurvivorsCount()}/${state.survivors.size}",
                    color = if (state.isSpectatorMode) DormTokens.EnergyCyan else DormTokens.SafeGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                    Text(
                        text = "⏱ $timerText",
                        color = if (state.phase == GamePhase.COUNTDOWN) DormTokens.WarningAmber else DormTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Image(
                        painter = painterResource(R.drawable.icon_action_ghost),
                        contentDescription = "猛鬼",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.phase == GamePhase.COUNTDOWN) "待入场" else "Lv.${state.ghost.level}",
                        color = DormTokens.DangerCrimson,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (state.phase == GamePhase.PLAYING) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "♥ ${state.ghost.hp.toInt()}/${state.ghost.maxHp.toInt()}",
                            color = Color(0xFFFF9AAD),
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HudControls(state.speedMultiplier, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
            }
        }
    }
}

internal fun ghostHuntHint(state: GameState): String? {
    val ghost = state.ghost
    val room = state.roomById(ghost.targetRoomId)
    return when {
        state.phase == GamePhase.COUNTDOWN -> "猛鬼尚未苏醒 · 拖动地图侦察宿舍"
        ghost.stunTimer > 0f -> "被控中 · 眩晕 ${ceil(ghost.stunTimer).toInt()}s"
        ghost.rootTimer > 0f -> "被控中 · 定身 ${ceil(ghost.rootTimer).toInt()}s"
        ghost.state == GhostState.RETREATING -> "正在返回祭坛 · 可随时切换目标"
        ghost.state == GhostState.HEALING -> "正在祭坛回血 · 点门或推摇杆出击"
        room == null -> null
        ghost.state == GhostState.ATTACKING_DOOR -> "🎯 正在破门 ${room.label} · 点击其他宿舍可切换目标"
        ghost.state == GhostState.ENTERING_ROOM -> "🎯 正在闯入 ${room.label}"
        else -> "🎯 正在前往 ${room.label} · 点击其他宿舍可切换目标"
    }
}

@Composable
internal fun GhostHudBar(
    tick: Int,
    state: GameState,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    val ghost = state.ghost
    val waiting = state.phase == GamePhase.COUNTDOWN
    val remaining = ceil((state.survivalLimitSeconds - state.elapsedSeconds).coerceAtLeast(0f)).toInt()
    val timerText = if (waiting) "苏醒 ${ceil(state.countdownRemaining).toInt()}s"
    else "天亮 %02d:%02d".format(remaining / 60, remaining % 60)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.95f),
        shape = RoundedCornerShape(DormTokens.RadiusLg),
        border = BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.icon_action_ghost),
                    contentDescription = null,
                    modifier = Modifier.size(21.dp)
                )
                Surface(
                    color = DormTokens.GhostSurface,
                    shape = RoundedCornerShape(DormTokens.RadiusSm),
                    border = BorderStroke(1.dp, DormTokens.DangerCrimson)
                ) {
                    Text(
                        text = "Lv.${ghost.level} 猎梦",
                        color = DormTokens.GhostAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GhostHudMeter(ghost.hpRatio, DormTokens.DangerCrimson, DormTokens.GhostAccent)
                    GhostHudMeter(ghost.xpRatio, DormTokens.GhostPurple, DormTokens.EnergyCyan)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "♥ ${ghost.hp.toInt()}/${ghost.maxHp.toInt()}",
                        color = Color(0xFFFFCED9),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false
                    )
                    Text(
                        "XP ${(ghost.xpRatio * 100).toInt()}%",
                        color = Color(0xFFC6A1FF),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🎯 猎物 ${state.aliveSurvivorsCount()}/${state.survivors.size}",
                    color = DormTokens.GhostAccent,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(DormTokens.RadiusSm)) {
                    Text(
                        text = "⏱ $timerText",
                        color = if (waiting) DormTokens.WarningAmber else DormTokens.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                    )
                }
                HudControls(state.speedMultiplier, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
            }
        }
    }
}

@Composable
internal fun GhostHudMeter(ratio: Float, startColor: Color, endColor: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(7.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(DormTokens.NightBg, cornerRadius = radius)
        val filled = size.width * ratio
        if (filled > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(startColor, endColor), endX = size.width),
                size = Size(filled, size.height),
                cornerRadius = radius
            )
        }
        drawRoundRect(DormTokens.BorderSubtle, cornerRadius = radius, style = Stroke(width = 1.dp.toPx()))
    }
}

@Composable
internal fun GhostActionDock(
    tick: Int,
    state: GameState,
    isFollowing: Boolean,
    onSkill: (GhostSkillType) -> Unit,
    onRetreat: () -> Unit,
    onFollow: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    val g = state.ghost
    val canAct = state.phase == GamePhase.PLAYING && !state.isPaused &&
        g.state != GhostState.WAITING && g.state != GhostState.DEAD
    val stunned = g.state == GhostState.STUNNED || g.stunTimer > 0f

    fun skillStatus(level: Int, cooldown: Float, active: Boolean = false): String = when {
        g.level < level -> "Lv.${level}解锁"
        !canAct -> "待入场"
        stunned -> "被控中"
        active -> "释放中"
        cooldown > 0f -> "${ceil(cooldown).toInt()}s"
        else -> "就绪"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostActionTile(
                label = "狂暴",
                icon = "🔥",
                status = skillStatus(GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL, g.rageCooldown, g.isRaging),
                accent = DormTokens.DangerCrimson,
                enabled = canAct && !stunned && g.level >= GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL && g.rageCooldown <= 0f,
                highlighted = g.isRaging,
                onClick = { onSkill(GhostSkillType.RAGE) }
            )
            GhostActionTile(
                label = "震撼",
                icon = "⚡",
                status = skillStatus(GameBalanceConfig.GHOST_SHOCK_UNLOCK_LEVEL, g.shockCooldown),
                accent = DormTokens.GhostPurple,
                enabled = canAct && !stunned && g.level >= GameBalanceConfig.GHOST_SHOCK_UNLOCK_LEVEL && g.shockCooldown <= 0f,
                onClick = { onSkill(GhostSkillType.SHOCK) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostActionTile(
                label = "回祭坛",
                icon = "🩸",
                status = when {
                    !canAct -> "待入场"
                    stunned -> "被控中"
                    g.rootTimer > 0f -> "定身中"
                    g.state == GhostState.HEALING -> "回血中"
                    g.state == GhostState.RETREATING -> "撤退中"
                    else -> "撤退回血"
                },
                accent = DormTokens.SafeGreen,
                enabled = canAct && !stunned,
                onClick = onRetreat
            )
            GhostActionTile(
                label = "锁定鬼",
                icon = "",
                iconRes = R.drawable.icon_action_ghost,
                status = if (isFollowing) "跟随中" else "自由视角",
                accent = DormTokens.DangerCrimson,
                statusColor = if (isFollowing) DormTokens.GoldYellow else DormTokens.TextSecondary,
                enabled = state.phase == GamePhase.COUNTDOWN || canAct,
                highlighted = isFollowing,
                onClick = onFollow
            )
        }
    }
}

@Composable
internal fun GhostActionTile(
    label: String,
    icon: String,
    status: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    @DrawableRes iconRes: Int? = null,
    highlighted: Boolean = false,
    statusColor: Color = accent
) {
    Surface(
        modifier = Modifier
            .width(62.dp)
            .heightIn(min = 62.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(DormTokens.RadiusMd),
        color = if (enabled || highlighted) DormTokens.NightBg.copy(alpha = 0.95f) else DormTokens.CardElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.4.dp, if (enabled || highlighted) accent else DormTokens.BorderAccent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .background(accent.copy(alpha = if (highlighted) 0.25f else if (enabled) 0.15f else 0f))
                .padding(horizontal = 2.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
        ) {
            if (iconRes == null) {
                Text(icon, fontSize = 20.sp, lineHeight = 21.sp, color = accent.copy(alpha = if (enabled) 1f else 0.55f))
            } else {
                Image(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(21.dp))
            }
            Text(label, color = DormTokens.TextPrimary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                status,
                color = if (enabled || highlighted) statusColor else DormTokens.TextSecondary,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
                softWrap = false
            )
        }
    }
}

internal fun Modifier.hudAction(label: String, onClick: () -> Unit): Modifier =
    semantics { contentDescription = label }.clickable(role = Role.Button, onClick = onClick)

@Composable
internal fun HudControls(
    speed: Int,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.hudAction("切换倍速", onToggleSpeed),
            color = DormTokens.GhostPurple.copy(alpha = 0.28f),
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
        ) {
            Text(
                text = "${speed}x",
                color = Color(0xFFE5D1FF),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction(if (isMuted) "取消静音" else "静音", onToggleMute),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = if (isMuted) "🔇" else "🔊",
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction("帮助", onShowHelp),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = "?",
                color = DormTokens.EnergyCyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction("暂停", onPause),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = "⏸",
                color = DormTokens.TextPrimary,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
internal fun InteractiveMiniMap(
    tick: Int,
    state: GameState,
    camera: CameraController,
    camera3d: Camera3DController? = null,
    is3DMode: Boolean = false,
    onJump: (Float, Float) -> Unit
) {
    var cachedRoomsSig by remember(state) { mutableIntStateOf(Int.MIN_VALUE) }
    var cachedRoomsImage by remember(state) { mutableStateOf<ImageBitmap?>(null) }
    val frustumPath = remember { Path() }

    Surface(
        color = Color(0xDC0F0C1A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent),
        modifier = Modifier
            .size(width = 88.dp, height = 86.dp)
            .pointerInput(state, is3DMode, camera3d) {
                detectTapGestures { pos ->
                    onJump(pos.x / size.width, pos.y / size.height)
                }
            }
            .pointerInput(state, is3DMode, camera3d) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onJump(change.position.x / size.width, change.position.y / size.height)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            @Suppress("UNUSED_VARIABLE")
            val frameSync = tick
            val sx = size.width / state.mapWidth.toFloat()
            val sy = size.height / state.mapHeight.toFloat()
            val player = state.player()
            val playerRoomId = player?.roomId

            // 1. 仅在房间归属、目标或存活状态变化时重绘静态房间图层
            var sig = (playerRoomId ?: -1) * 31 + if (state.isGhostPlayerMode) state.ghost.targetRoomId ?: -1 else -1
            for (room in state.rooms) {
                val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                val code = when {
                    owner != null && !owner.isAlive -> 3
                    state.isGhostPlayerMode && room.id == state.ghost.targetRoomId -> 4
                    room.id == playerRoomId -> 1
                    owner != null -> 2
                    else -> 0
                }
                sig = sig * 31 + code
            }
            var roomImg = cachedRoomsImage
            if (roomImg == null || cachedRoomsSig != sig) {
                val tileScale = 6
                val bmp = android.graphics.Bitmap.createBitmap(
                    state.mapWidth * tileScale, state.mapHeight * tileScale,
                    android.graphics.Bitmap.Config.ARGB_8888
                )
                val canvas = android.graphics.Canvas(bmp)
                val paint = android.graphics.Paint()
                for (room in state.rooms) {
                    val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                    val color = when {
                        owner != null && !owner.isAlive -> Color(0xFF5A1D2B)
                        state.isGhostPlayerMode && room.id == state.ghost.targetRoomId -> DormTokens.DangerCrimson
                        room.id == playerRoomId -> DormTokens.SafeGreen
                        owner != null -> DormTokens.EnergyCyan.copy(alpha = 0.72f)
                        else -> DormTokens.TextMuted.copy(alpha = 0.42f)
                    }
                    paint.color = color.toArgb()
                    for (tilePos in room.floorTiles) {
                        val l = tilePos.x * tileScale.toFloat()
                        val t = tilePos.y * tileScale.toFloat()
                        canvas.drawRect(l, t, l + tileScale + 0.5f, t + tileScale + 0.5f, paint)
                    }
                }
                roomImg = bmp.asImageBitmap()
                cachedRoomsImage = roomImg
                cachedRoomsSig = sig
            }
            drawImage(roomImg, dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)))

            // 1.5 找房阶段在小地图标注玩家当前位置（绿点白边）
            if (player != null && player.isAlive && !player.isSleeping) {
                val pCenter = Offset(player.x * sx, player.y * sy)
                drawCircle(Color.White, radius = 5.5f, center = pCenter)
                drawCircle(DormTokens.SafeGreen, radius = 3.8f, center = pCenter)
            }

            // 2. 猛鬼红点（加白边提升小地图辨识度）
            if (state.phase == GamePhase.PLAYING) {
                val gCenter = Offset(state.ghost.x * sx, state.ghost.y * sy)
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 6.5f, center = gCenter)
                drawCircle(DormTokens.DangerCrimson, radius = 4.8f, center = gCenter)
            }

            // 3. 白色当前视野框
            if (is3DMode && camera3d != null) {
                val quad = camera3d.visibleGroundQuad()
                frustumPath.reset()
                frustumPath.moveTo(quad[0].first * sx, quad[0].second * sy)
                for (i in 1 until quad.size) frustumPath.lineTo(quad[i].first * sx, quad[i].second * sy)
                frustumPath.close()
                drawPath(frustumPath, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2f))
            } else {
                val bounds = camera.visibleTileBounds()
                drawRect(
                    color = Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(bounds[0] * sx, bounds[1] * sy),
                    size = Size(bounds[2] * sx, bounds[3] * sy),
                    style = Stroke(width = 2f)
                )
            }
        }
    }
}

@Composable
internal fun VirtualJoystick(
    modifier: Modifier = Modifier,
    ghostMode: Boolean = false,
    onMove: (Float, Float) -> Unit
) {
    val move by rememberUpdatedState(onMove)
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    val arrowPaths = remember { Array(4) { Path() } }
    var cachedRadius by remember { mutableFloatStateOf(-1f) }
    Box(
        modifier = modifier
            .size(if (ghostMode) 112.dp else 124.dp)
            .semantics { contentDescription = "方向摇杆" }
            .pointerInput(Unit) {
                val centerPx = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.width / 2f * 0.68f
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                active.consume()
                                val raw = active.position - centerPx
                                val len = hypot(raw.x, raw.y)
                                knobOffset = if (len > maxR) Offset(raw.x / len * maxR, raw.y / len * maxR) else raw
                                move(knobOffset.x / maxR, knobOffset.y / maxR)
                            } else if (knobOffset != Offset.Zero) {
                                knobOffset = Offset.Zero
                                move(0f, 0f)
                            }
                        }
                    }
                } finally {
                    knobOffset = Offset.Zero
                    move(0f, 0f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(color = Color(0x88161326), radius = r, center = center)
            if (ghostMode) {
                drawCircle(
                    color = DormTokens.DangerCrimson.copy(alpha = 0.65f),
                    radius = r - 1.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                drawCircle(DormTokens.BorderAccent, r, center, style = Stroke(width = 3f))
            }

            if (cachedRadius != r) {
                cachedRadius = r
                val d = r * 0.70f
                val a = 7f
                arrowPaths[0].apply {
                    reset(); moveTo(center.x, center.y - d - a); lineTo(center.x - a, center.y - d + a * 0.6f); lineTo(center.x + a, center.y - d + a * 0.6f); close()
                }
                arrowPaths[1].apply {
                    reset(); moveTo(center.x, center.y + d + a); lineTo(center.x - a, center.y + d - a * 0.6f); lineTo(center.x + a, center.y + d - a * 0.6f); close()
                }
                arrowPaths[2].apply {
                    reset(); moveTo(center.x - d - a, center.y); lineTo(center.x - d + a * 0.6f, center.y - a); lineTo(center.x - d + a * 0.6f, center.y + a); close()
                }
                arrowPaths[3].apply {
                    reset(); moveTo(center.x + d + a, center.y); lineTo(center.x + d - a * 0.6f, center.y - a); lineTo(center.x + d - a * 0.6f, center.y + a); close()
                }
            }
            val arrowColor = DormTokens.TextSecondary.copy(alpha = 0.72f)
            val knobCenter = center + knobOffset
            if (ghostMode) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(DormTokens.DangerCrimson.copy(alpha = 0.56f), Color.Transparent), knobCenter, r * 0.56f),
                    radius = r * 0.56f,
                    center = knobCenter
                )
                drawCircle(
                    brush = Brush.linearGradient(listOf(DormTokens.GhostGradientTop, DormTokens.GhostGradientBottom)),
                    radius = r * 0.39f,
                    center = knobCenter
                )
                drawCircle(
                    color = Color(0xFFFFCED9),
                    radius = r * 0.39f,
                    center = knobCenter,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                for (path in arrowPaths) drawPath(path, arrowColor)
                drawCircle(DormTokens.SafeGreen.copy(alpha = 0.92f), r * 0.34f, knobCenter)
            }
        }
    }
}

@Composable
internal fun BuildingIconBox(type: BuildingType, size: Dp = 36.dp) {
    @DrawableRes val res: Int = when (type) {
        BuildingType.TURRET -> R.drawable.sprite_turret
        BuildingType.GAME_CONSOLE -> R.drawable.sprite_console
        BuildingType.REPAIR_STATION -> R.drawable.sprite_repair
        BuildingType.COPPER_MINE -> R.drawable.sprite_mine
        BuildingType.ENERGY_SHIELD -> R.drawable.sprite_shield_tech
        BuildingType.FRIDGE -> R.drawable.sprite_tech_fridge
        BuildingType.TALISMAN_LAUNCHER -> R.drawable.sprite_talisman_tech
        BuildingType.ATM -> R.drawable.sprite_tech_atm
        BuildingType.TRAP_NET -> R.drawable.sprite_tech_trap_net
        BuildingType.THORNS -> R.drawable.sprite_tech_thorns
        BuildingType.GUILLOTINE -> R.drawable.sprite_tech_guillotine
        BuildingType.WATCH_TOWER -> R.drawable.sprite_tech_watch_tower
        BuildingType.PARTICLE_ACCELERATOR -> R.drawable.sprite_tech_accelerator
        BuildingType.HOLY_WATER -> R.drawable.sprite_tech_holy_water
        BuildingType.FROST_TURRET -> R.drawable.sprite_tech_frost_turret
        BuildingType.TESLA_COIL -> R.drawable.sprite_tech_tesla_coil
        BuildingType.GOLD_MAGNET -> R.drawable.sprite_tech_gold_magnet
        BuildingType.EMP_JAMMER -> R.drawable.sprite_tech_emp_jammer
        BuildingType.BARBED_MINE -> R.drawable.sprite_tech_barbed_mine
        else -> 0
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(DormTokens.NightBg),
        contentAlignment = Alignment.Center
    ) {
        if (res != 0) {
            Image(painter = painterResource(res), contentDescription = type.displayName, modifier = Modifier.size(size * 0.84f))
        } else {
            Text(
                text = type.iconSymbol,
                color = DormTokens.EnergyCyan,
                fontSize = (size.value * 0.52f).sp
            )
        }
    }
}

@Composable
internal fun ControlsHelpDialog(ghostMode: Boolean, onDismiss: () -> Unit) {
    val accent = if (ghostMode) DormTokens.DangerCrimson else DormTokens.EnergyCyan
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (ghostMode) "猎梦模式 · 操作说明" else "操作与图标说明",
                    color = DormTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                val tips = if (ghostMode) listOf(
                    "🎯 点门狩猎" to "点有猎物的宿舍或房门，自动寻路、破门并淘汰舍友。",
                    "🕹 摇杆走位" to "摇杆、WASD 或方向键可接管移动，贴近房门松手即可攻门。",
                    "3D 镜头" to "双指扭转或按 ⟲/⟳ 旋转，点低镜/俯视/高空换机位，点 3D/2D 切换渲染。",
                    "🔥 主动技能" to "Lv.3 狂暴，Lv.5 震撼。符咒可打断技能并眩晕 3 秒。",
                    "🩸 回祭坛" to "撤离战斗并回血，途中可点门或推摇杆再次出击。诱捕器可拦截撤退。",
                    "🗺 锁定鬼" to "跟随猛鬼。拖图或点小地图切换为自由视角。"
                ) else listOf(
                    "🕹 方向移动" to "倒计时阶段控制角色寻找空宿舍",
                    "🖐 拖动缩放" to "单指拖屏平移，双指捏合或用＋/－缩放",
                    "3D 镜头" to "双指扭转或按 ⟲/⟳ 旋转，点低镜/俯视/高空换机位，点 3D/2D 切换渲染",
                    "🗺 小地图" to "点击/拖动小地图瞬移视角",
                    "🛏 上床防御" to "进空房点亮上床，再点地板建造",
                    "🔧 功能按钮" to "应急修门 / 回到自己房间 / 追踪猛鬼",
                    "👆 建造技巧" to "点图标预览说明与射程，再点直接建"
                )
                tips.forEach { (icon, desc) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = icon,
                                color = DormTokens.GoldYellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(desc, color = DormTokens.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = DormTokens.NightBg)
                ) {
                    Text("知道了", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

