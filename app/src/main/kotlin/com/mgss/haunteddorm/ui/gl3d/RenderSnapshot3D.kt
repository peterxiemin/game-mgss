package com.mgss.haunteddorm.ui.gl3d

import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.DoorSide
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.VisualEffectType
import java.util.Collections
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

data class DoorSnapshot3D(
    val center: Vec3, val side: DoorSide, val level: Int, val hp: Float, val maxHp: Float,
    val closed: Boolean, val broken: Boolean, val shield: Float, val hitFlash: Float,
    val shake: Float, val underAttack: Float, val canUpgrade: Boolean
) {
    val hpRatio get() = if (maxHp > 0f) (hp / maxHp).coerceIn(0f, 1f) else 0f

    fun pose(time: Float): DoorPose3D {
        val yaw = when (side) {
            DoorSide.TOP, DoorSide.BOTTOM -> 0f
            DoorSide.LEFT, DoorSide.RIGHT -> 90f
        }
        val localOffset = sin(time * 61f) * shake.coerceIn(0f, 0.35f) * 0.21f
        val offset = if (yaw == 0f) Vec3(localOffset, 0f, 0f) else Vec3(0f, 0f, localOffset)
        if (closed || broken) return DoorPose3D(center + offset, yaw, yaw)
        val hinge = if (yaw == 0f) Vec3(-0.38f, 0f, 0f) else Vec3(0f, 0f, 0.38f)
        val inward = when (side) {
            DoorSide.TOP, DoorSide.RIGHT -> 1f
            DoorSide.BOTTOM, DoorSide.LEFT -> -1f
        }
        val openCenter = center + hinge + if (yaw == 0f) {
            Vec3(0.1f, 0f, 0.35f * inward)
        } else Vec3(0.35f * inward, 0f, -0.1f)
        val openYaw = yaw + if (yaw == 0f) -76f * inward else 76f * inward
        return DoorPose3D(center, yaw, openYaw, openCenter)
    }
}

data class DoorPose3D(val frameCenter: Vec3, val frameYaw: Float, val slabYaw: Float, val slabCenter: Vec3 = frameCenter)

data class BedSnapshot3D(
    val tile: GridPos, val level: Int, val sleepingAvatar: Int?, val blanketColor: Long?, val canUpgrade: Boolean
)

data class BuildingSnapshot3D(
    val id: Int, val type: BuildingType, val tile: GridPos, val level: Int,
    val angleRad: Float, val disabled: Boolean, val canUpgrade: Boolean,
    val fireRecoil: Float = 0f
)

data class RoomSnapshot3D(
    val id: Int, val center: Vec3, val isPlayerRoom: Boolean, val isWatchedRoom: Boolean,
    val door: DoorSnapshot3D, val bed: BedSnapshot3D,
    val buildings: List<BuildingSnapshot3D>, val buildableTiles: List<GridPos>
)

data class SurvivorSnapshot3D(
    val id: Int, val position: Vec3, val avatar: Int, val isPlayer: Boolean, val facingLeft: Boolean,
    val color: Long, val gaitFrame: Int, val walkPhase: Float, val walkBlend: Float,
    val facingYawDeg: Float = 0f
)

data class GhostSnapshot3D(
    val position: Vec3, val level: Int, val state: GhostState, val hpRatio: Float, val xpRatio: Float,
    val raging: Boolean, val frosted: Boolean, val stunned: Boolean, val rooted: Boolean,
    val hitFlash: Float, val animPhase: Float,
    val facingYawDeg: Float = 0f,
    val isMoving: Boolean = false,
    val attackLunge: Float = 0f
) {
    val visible get() = state != GhostState.WAITING && state != GhostState.DEAD
    val hover get() = sin(animPhase * 3.2f) * 0.09f + 0.13f
    val visualScale get() = if (raging) 1.18f else 1f
}

data class ProjectileSnapshot3D(
    val id: Int, val from: Vec3, val position: Vec3, val color: Long,
    val radius: Float, val frost: Boolean, val talisman: Boolean, val net: Boolean
)

data class EffectSnapshot3D(
    val id: Int, val type: VisualEffectType, val position: Vec3, val target: Vec3,
    val radius: Float, val color: Long, val remaining: Float
)

data class FloatingTextSnapshot3D(val position: Vec3, val text: String, val color: Long, val remaining: Float)

data class RangePreview3D(val tile: GridPos, val radius: Float)

class RenderSnapshot3D internal constructor(
    val camera: CameraFrame3D,
    val time: Float,
    val phase: GamePhase,
    val altar: Vec3,
    val rooms: List<RoomSnapshot3D>,
    val survivors: List<SurvivorSnapshot3D>,
    val ghost: GhostSnapshot3D,
    val projectiles: List<ProjectileSnapshot3D>,
    val effects: List<EffectSnapshot3D>,
    val floatingTexts: List<FloatingTextSnapshot3D>,
    val selectedTile: GridPos?,
    val previewRange: RangePreview3D?,
    val dangerAlert: Boolean,
    val playerDoorDanger: Float
)

object SnapshotBuilder3D {
    fun capture(
        state: GameState,
        camera: CameraFrame3D,
        time: Float = state.elapsedSeconds,
        selectedTile: GridPos? = null,
        previewRange: Pair<GridPos, Float>? = null,
        watchedSurvivorId: Int? = null,
        energyCostMultiplier: Float = 1f
    ): RenderSnapshot3D {
        val player = state.player()
        val owners = state.survivors.associateBy { it.id }
        val playerRoomId = player?.roomId
        val playerDoor = state.roomById(playerRoomId)?.door
        val rooms = state.rooms.map { room ->
            val owner = owners[room.ownerSurvivorId]
            val sleeper = owner?.takeIf { it.isAlive && it.isSleeping }
            val isOwn = room.id == playerRoomId
            val activePlayer = player?.takeIf { isOwn && it.isAlive && it.isSleeping }
            val canInspect = activePlayer != null
            val coins = activePlayer?.coins ?: 0.0
            val energy = activePlayer?.energy ?: 0.0
            val door = room.door
            RoomSnapshot3D(
                room.id, Vec3(room.centerX, 0f, room.centerY), isOwn,
                watchedSurvivorId != null && owner?.id == watchedSurvivorId,
                DoorSnapshot3D(
                    doorCenter3D(door), door.doorSide, door.level, door.hp, door.maxHp,
                    door.isClosed, door.isBroken, door.shieldTimer, door.hitFlashTimer, door.shakeTimer,
                    door.underAttackTimer, canInspect && UpgradeAdvisor.checkDoor(room, coins, energy).canUpgrade
                ),
                BedSnapshot3D(
                    room.bedPos, room.bedLevel, sleeper?.avatarIndex, sleeper?.colorHex,
                    canInspect && UpgradeAdvisor.checkBed(room, coins, energy).canUpgrade
                ),
                immutable(room.buildings.map {
                    val age = state.elapsedSeconds - it.lastFireElapsed
                    val recoil = if (age >= 0f && age < 0.18f &&
                        (it.type == BuildingType.TURRET || it.type == BuildingType.FROST_TURRET)
                    ) (1f - age / 0.18f).coerceIn(0f, 1f) else 0f
                    BuildingSnapshot3D(
                        it.id, it.type, it.pos, it.level, it.angleRad, it.disabledTimer > 0f,
                        canInspect && UpgradeAdvisor.checkBuilding(room, it, coins, energy, energyCostMultiplier).canUpgrade,
                        recoil
                    )
                }),
                if (canInspect) immutable(room.buildableTiles()) else emptyList()
            )
        }
        val survivors = state.survivors.filter { it.isAlive && !it.isSleeping }.map { survivor ->
            val gait = if (survivor.walkBlend > 0.15f) {
                Math.floorMod(floor(survivor.walkPhase / 1.5707963f + 0.5f).toInt(), 4)
            } else 0
            val yawDeg = if (hypot(survivor.vx, survivor.vy) > 0.05f) {
                atan2(survivor.vx, survivor.vy) / DEG_TO_RAD
            } else if (survivor.facingLeft) -32f else 32f
            SurvivorSnapshot3D(
                survivor.id, Vec3(survivor.x, 0f, survivor.y), survivor.avatarIndex, survivor.isPlayer,
                survivor.facingLeft, survivor.colorHex, gait, survivor.walkPhase, survivor.walkBlend, yawDeg
            )
        }
        val ghost = state.ghost
        val ghostTarget = when {
            ghost.state == GhostState.ATTACKING_DOOR ->
                state.roomById(ghost.targetRoomId)?.let { doorCenter3D(it.door) }
            ghost.path.isNotEmpty() -> {
                val wp = ghost.path.first()
                Vec3(wp.x + 0.5f, 0f, wp.y + 0.5f)
            }
            ghost.targetRoomId != null ->
                state.roomById(ghost.targetRoomId)?.let { Vec3(it.centerX, 0f, it.centerY) }
            else -> null
        }
        val ghostYawDeg = if (ghostTarget != null) {
            val dx = ghostTarget.x - ghost.x
            val dz = ghostTarget.z - ghost.y
            if (hypot(dx, dz) > 0.05f) atan2(dx, dz) / DEG_TO_RAD else 0f
        } else 0f
        val ghostMoving = ghost.state in setOf(
            GhostState.MOVING_TO_DOOR, GhostState.CHASING_OUTSIDE, GhostState.RETREATING,
            GhostState.ENTERING_ROOM, GhostState.PATROLLING
        ) && ghost.stunTimer <= 0f && ghost.rootTimer <= 0f
        val ghostAttackLunge = if (ghost.state == GhostState.ATTACKING_DOOR && ghost.atkInterval > 0f) {
            ((ghost.atkTimer / ghost.atkInterval - 0.55f) / 0.45f).coerceIn(0f, 1f)
        } else 0f
        return RenderSnapshot3D(
            camera, time, state.phase, state.ghostSpawnPos.center3D(), immutable(rooms), immutable(survivors),
            GhostSnapshot3D(
                Vec3(ghost.x, 0f, ghost.y), ghost.level, ghost.state, ghost.hpRatio, ghost.xpRatio, ghost.isRaging,
                ghost.frostSlowTimer > 0f, ghost.stunTimer > 0f, ghost.rootTimer > 0f, ghost.hitFlashTimer,
                ghost.animPhase, ghostYawDeg, ghostMoving, ghostAttackLunge
            ),
            immutable(state.projectiles.map {
                ProjectileSnapshot3D(
                    it.id, Vec3(it.fromX, 0.38f, it.fromY), Vec3(it.x, 0.68f, it.y), it.colorHex,
                    it.radius, it.isFrost, it.isTalisman, it.isNet
                )
            }),
            immutable(state.effects.map {
                EffectSnapshot3D(
                    it.id, it.type, Vec3(it.x, 0f, it.y), Vec3(it.targetX, 0f, it.targetY), it.radius,
                    it.colorHex, lifeRatio(it.life, it.maxLife)
                )
            }),
            immutable(state.floatingTexts.map {
                FloatingTextSnapshot3D(Vec3(it.x, 0f, it.y), it.text, it.colorHex, lifeRatio(it.life, it.maxLife))
            }),
            selectedTile, previewRange?.takeIf { it.second.isFinite() && it.second > 0f }
                ?.let { RangePreview3D(it.first, it.second) },
            state.alerts.lastOrNull()?.isDanger == true,
            maxOf(playerDoor?.underAttackTimer ?: 0f, playerDoor?.hitFlashTimer ?: 0f).coerceIn(0f, 1f)
        )
    }

    private fun lifeRatio(life: Float, maxLife: Float) = if (maxLife > 0f) (life / maxLife).coerceIn(0f, 1f) else 0f
    private fun <T> immutable(items: List<T>): List<T> = Collections.unmodifiableList(items)
}

internal fun GridPos.center3D(height: Float = 0f) = Vec3(x + 0.5f, height, y + 0.5f)
