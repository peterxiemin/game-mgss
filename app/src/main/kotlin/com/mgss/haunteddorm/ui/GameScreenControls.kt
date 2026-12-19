package com.mgss.haunteddorm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.ui.design.DormTokens
import com.mgss.haunteddorm.ui.gl3d.Camera3DController
import kotlin.math.roundToInt

internal sealed class ActiveInspector {
    data class BuildTile(val roomId: Int, val pos: GridPos) : ActiveInspector()
    data class UpgradeBed(val roomId: Int) : ActiveInspector()
    data class UpgradeDoor(val roomId: Int) : ActiveInspector()
    data class UpgradeBuilding(val roomId: Int, val pos: GridPos) : ActiveInspector()
}

@Composable
internal fun GameInspectorHost(
    inspector: ActiveInspector?,
    engine: GameEngine,
    bonuses: MetaBonuses,
    soundSink: SoundSink,
    feedbackText: String?,
    onInspectedTypeChange: (BuildingType) -> Unit,
    onFeedbackChange: (String?) -> Unit,
    onClose: () -> Unit,
    onHudChanged: () -> Unit
) {
    val state = engine.state
    when (val active = inspector) {
        is ActiveInspector.BuildTile -> {
            val room = state.roomById(active.roomId)
            val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            if (room != null && owner != null && owner.isAlive) {
                BuildFacilitySheet(
                    room = room,
                    coins = owner.coins.toInt(),
                    energy = owner.energy.toInt(),
                    energyCostMult = bonuses.energyCostMultiplier,
                    onInspectedTypeChange = onInspectedTypeChange,
                    onBuild = { type ->
                        if (engine.tryBuild(room.id, type, active.pos)) {
                            onClose()
                            onHudChanged()
                        } else {
                            soundSink.play(SoundEffect.UI_DENY)
                        }
                    },
                    onDismiss = onClose
                )
            }
        }

        is ActiveInspector.UpgradeBed -> {
            val room = state.roomById(active.roomId)
            val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            if (room != null && owner != null && owner.isAlive) {
                val status = UpgradeAdvisor.checkBed(room, owner.coins, owner.energy)
                UpgradeBedDialog(
                    room = room,
                    status = status,
                    feedbackText = feedbackText,
                    onUpgrade = {
                        if (engine.tryUpgradeBed(room.id)) {
                            onHudChanged()
                            val after = UpgradeAdvisor.checkBed(room, owner.coins, owner.energy)
                            if (!after.canUpgrade) {
                                onClose()
                            } else {
                                val curDef = GameBalanceConfig.bedDef(room.bedLevel)
                                onFeedbackChange("✓ 已升至 Lv.${room.bedLevel}（${curDef.name}）· 可继续升级")
                            }
                        }
                    },
                    onDismiss = onClose
                )
            }
        }

        is ActiveInspector.UpgradeDoor -> {
            val room = state.roomById(active.roomId)
            val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            if (room != null && owner != null && owner.isAlive) {
                if (room.door.isBroken) {
                    LaunchedEffect(active) { onClose() }
                } else {
                    val status = UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy)
                    UpgradeDoorDialog(
                        room = room,
                        doorMult = bonuses.doorHpMultiplier,
                        status = status,
                        feedbackText = feedbackText,
                        onUpgrade = {
                            if (engine.tryUpgradeDoor(room.id)) {
                                onHudChanged()
                                val after = UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy)
                                if (!after.canUpgrade) {
                                    onClose()
                                } else {
                                    onFeedbackChange("✓ 已升至 Lv.${room.door.level}（已回满血）· 可继续升级")
                                }
                            }
                        },
                        onDismiss = onClose
                    )
                }
            }
        }

        is ActiveInspector.UpgradeBuilding -> {
            val room = state.roomById(active.roomId)
            val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            val building = room?.buildingAt(active.pos)
            if (room != null && owner != null && owner.isAlive && building != null) {
                val status = UpgradeAdvisor.checkBuilding(room, building, owner.coins, owner.energy, bonuses.energyCostMultiplier)
                UpgradeBuildingDialog(
                    building = building,
                    energyMult = bonuses.energyCostMultiplier,
                    status = status,
                    feedbackText = feedbackText,
                    onUpgrade = {
                        if (engine.tryUpgradeBuilding(room.id, active.pos)) {
                            onHudChanged()
                            val after = UpgradeAdvisor.checkBuilding(room, building, owner.coins, owner.energy, bonuses.energyCostMultiplier)
                            if (!after.canUpgrade) {
                                onClose()
                            } else {
                                onFeedbackChange("✓ 已升至 ${building.type.displayName} Lv.${building.level} · 可继续升级")
                            }
                        }
                    },
                    onSell = {
                        if (engine.trySellBuilding(room.id, active.pos)) {
                            onClose()
                            onHudChanged()
                        }
                    },
                    onDismiss = onClose
                )
            }
        }

        null -> Unit
    }
}

@Composable
internal fun RenderModeControls(
    is3DMode: Boolean,
    pitchLabel: String,
    onToggle: () -> Unit,
    onRotate: (Float) -> Unit,
    onPitch: () -> Unit
) {
    Surface(
        color = DormTokens.CardElevated.copy(alpha = 0.94f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.3.dp, DormTokens.EnergyCyan.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            CameraControl(if (is3DMode) "3D" else "2D → 3D", if (is3DMode) "切换为 2D" else "切换为 3D", onToggle, active = true)
            if (is3DMode) {
                CameraControl("⟲", "向左旋转 45 度", { onRotate(-45f) })
                CameraControl(pitchLabel, "切换镜头高度", onPitch, preset = true)
                CameraControl("⟳", "向右旋转 45 度", { onRotate(45f) })
            }
        }
    }
}

@Composable
private fun CameraControl(
    label: String,
    description: String,
    onClick: () -> Unit,
    active: Boolean = false,
    preset: Boolean = false
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    active -> DormTokens.EnergyCyan
                    preset -> DormTokens.NightBg
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = when {
                active -> DormTokens.NightBg
                preset -> DormTokens.GoldYellow
                else -> DormTokens.TextPrimary
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun ZoomControlPill(
    is3DMode: Boolean,
    camera: CameraController,
    camera3d: Camera3DController
) {
    Surface(
        color = DormTokens.CardElevated.copy(alpha = 0.92f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (is3DMode) camera3d.zoomCentered(0.82f) else camera.zoomCentered(0.82f)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "－",
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
            Text(
                text = if (is3DMode) {
                    "${(Camera3DController.DEFAULT_DISTANCE / camera3d.distance * 100f).roundToInt()}%"
                } else "${(camera.zoom * 100).toInt()}%",
                fontSize = 10.sp,
                color = DormTokens.TextSecondary,
                fontWeight = FontWeight.Bold,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (is3DMode) camera3d.zoomCentered(1.22f) else camera.zoomCentered(1.22f)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "＋",
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
        }
    }
}

@Composable
internal fun GameDockButtons(
    hudTick: Int,
    engine: GameEngine,
    camera: CameraController,
    camera3d: Camera3DController,
    is3DMode: Boolean,
    soundSink: SoundSink,
    emptyRoomAvailable: Boolean,
    onSleepEntered: () -> Unit,
    onHudChanged: () -> Unit
) {
    val state = engine.state
    val player = state.player()
    val playerRoom = state.roomById(player?.roomId)
    if (state.isGhostPlayerMode) {
        GhostActionDock(
            tick = hudTick,
            state = state,
            isFollowing = if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost,
            onSkill = { skill ->
                engine.tryUsePlayerGhostSkill(skill)
                onHudChanged()
            },
            onRetreat = {
                if (!engine.commandGhostRetreat()) soundSink.play(SoundEffect.UI_DENY)
                onHudChanged()
            },
            onFollow = {
                soundSink.play(SoundEffect.UI_CLICK)
                val follow = !(if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost)
                camera.isFollowingGhost = follow
                camera3d.isFollowingGhost = follow
                if (follow) {
                    camera.centerOnWorld(state.ghost.x, state.ghost.y)
                    camera3d.smoothCenterOnWorld(state.ghost.x, state.ghost.y)
                }
                onHudChanged()
            }
        )
    } else if (player != null && player.isAlive && !player.isSleeping && !state.isSpectatorMode) {
        DockIconTile(
            iconRes = R.drawable.icon_action_sleep,
            contentDesc = "上床睡觉",
            badge = if (emptyRoomAvailable) "上床" else "进房",
            bgColor = if (emptyRoomAvailable) Color(0xEC11301D) else DormTokens.CardElevated.copy(alpha = 0.88f),
            borderColor = if (emptyRoomAvailable) DormTokens.SafeGreen else DormTokens.BorderSubtle,
            badgeColor = if (emptyRoomAvailable) DormTokens.SafeGreen else DormTokens.TextMuted,
            enabled = emptyRoomAvailable,
            width = 60.dp,
            height = 60.dp,
            onClick = {
                if (engine.enterBedInCurrentRoom()) {
                    val r = engine.state.roomById(player.roomId)
                    if (r != null) {
                        camera.isFollowingPlayer = false
                        camera.centerOnWorld(r.centerX, r.centerY)
                        camera3d.isFollowingPlayer = false
                        camera3d.useLowAngleFollow = false
                        camera3d.smoothCenterOnWorld(r.centerX, r.centerY)
                    }
                    onSleepEntered()
                }
            }
        )
    } else {
        if (player != null && playerRoom != null && player.isAlive && !state.isSpectatorMode) {
            val cd = player.repairSkillCooldown
            val ready = cd <= 0f
            DockIconTile(
                iconRes = R.drawable.icon_action_repair,
                contentDesc = "应急维修",
                badge = if (ready) "就绪" else "${cd.toInt()}s",
                bgColor = if (ready) Color(0xEC11301D) else DormTokens.CardElevated.copy(alpha = 0.90f),
                borderColor = if (ready) DormTokens.SafeGreen else DormTokens.BorderSubtle,
                badgeColor = if (ready) DormTokens.SafeGreen else DormTokens.TextSecondary,
                enabled = ready,
                onClick = {
                    if (engine.tryUseEmergencyRepair(playerRoom.id)) onHudChanged()
                }
            )
            DockIconTile(
                iconRes = R.drawable.icon_action_home,
                contentDesc = "回到房间",
                badge = playerRoom.label,
                bgColor = DormTokens.CardElevated.copy(alpha = 0.92f),
                borderColor = DormTokens.BorderAccent,
                onClick = {
                    camera.isFollowingGhost = false
                    camera.isFollowingPlayer = false
                    camera.centerOnWorld(playerRoom.centerX, playerRoom.centerY)
                    camera3d.isFollowingGhost = false
                    camera3d.isFollowingPlayer = false
                    camera3d.smoothCenterOnWorld(playerRoom.centerX, playerRoom.centerY)
                }
            )
        }
        val followsGhost = if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost
        DockIconTile(
            iconRes = R.drawable.icon_action_ghost,
            contentDesc = "追踪猛鬼",
            badge = "L${state.ghost.level}",
            bgColor = if (followsGhost) Color(0xEE451328) else DormTokens.CardElevated.copy(alpha = 0.92f),
            borderColor = DormTokens.DangerCrimson.copy(alpha = if (followsGhost) 1f else 0.72f),
            onClick = {
                val follow = !(if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost)
                camera.isFollowingPlayer = false
                camera3d.isFollowingPlayer = false
                camera.isFollowingGhost = follow
                camera3d.isFollowingGhost = follow
                if (follow) {
                    camera.centerOnWorld(state.ghost.x, state.ghost.y)
                    camera3d.smoothCenterOnWorld(state.ghost.x, state.ghost.y)
                }
                onHudChanged()
            }
        )
    }
}
