package com.mgss.haunteddorm.game.strategy

import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostStateData
import com.mgss.haunteddorm.game.model.RoomState
import kotlin.math.hypot

/**
 * 猛鬼（猎梦者）AI 策略接口。
 * 后续修改猛鬼选目标逻辑、残血撤退阈值、技能释放策略只需实现此接口并注册到 StrategyRegistry。
 */
interface GhostStrategy {
    val id: String
    val displayName: String
    val description: String

    fun chooseTargetRoom(ghost: GhostStateData, state: GameState): Int?
    fun shouldRetreat(ghost: GhostStateData, state: GameState): Boolean
    fun shouldResumeHunt(ghost: GhostStateData, state: GameState): Boolean
    fun decideSkill(ghost: GhostStateData, targetRoom: RoomState?, state: GameState): GhostSkillType?
}

/**
 * 经典猎梦者策略：综合考虑距离与门血量/等级，避免撤退后立刻回头送死，血量低于 28% 撤退回血至 95%。
 */
class ClassicGhostStrategy : GhostStrategy {
    override val id = "classic_ghost"
    override val displayName = "经典猎梦"
    override val description = "综合评估距离与门防强度，残血 (<28%) 撤退祭坛回血，灵活释放狂暴与震撼。"

    override fun chooseTargetRoom(ghost: GhostStateData, state: GameState): Int? {
        val occupied = state.rooms.filter { room ->
            val ownerId = room.ownerSurvivorId ?: return@filter false
            val owner = state.survivors.firstOrNull { it.id == ownerId }
            owner != null && owner.isAlive
        }
        if (occupied.isEmpty()) return null

        return occupied.minByOrNull { room ->
            val dist = hypot((room.door.outsidePos.x - ghost.x).toDouble(), (room.door.outsidePos.y - ghost.y).toDouble()).toFloat()
            val doorPenalty = room.door.level * 5.5f + room.door.hpRatio * 4.0f
            val crossPenalty = if (room.isCrossfireRoom) 4.0f else 0f
            val retreatPenalty = if (room.id == ghost.lastRetreatedFromRoomId && occupied.size > 1) 16.0f else 0f
            dist + doorPenalty + crossPenalty + retreatPenalty
        }?.id
    }

    override fun shouldRetreat(ghost: GhostStateData, state: GameState): Boolean {
        val target = state.roomById(ghost.targetRoomId)
        // 若房门几乎将破 (<15%) 且鬼自身仍有 16% 以上血量，强行拼掉再撤
        if (target != null && !target.door.isBroken && target.door.hpRatio < 0.15f && ghost.hpRatio > 0.16f) {
            return false
        }
        return ghost.hpRatio < 0.35f
    }

    override fun shouldResumeHunt(ghost: GhostStateData, state: GameState): Boolean =
        ghost.hpRatio >= 0.95f

    override fun decideSkill(ghost: GhostStateData, targetRoom: RoomState?, state: GameState): GhostSkillType? {
        if (targetRoom == null) return null
        if (ghost.level >= 5 && ghost.shockCooldown <= 0f) {
            // 受到多门炮台齐射或持久僵持时释放「猛鬼震撼」瘫痪周围炮台
            if (ghost.attackDurationOnCurrentDoor >= 3.5f || ghost.hpRatio < 0.65f) {
                return GhostSkillType.SHOCK
            }
        }
        if (ghost.level >= 3 && ghost.rageCooldown <= 0f) {
            if (ghost.attackDurationOnCurrentDoor >= 2.2f || targetRoom.door.level >= ghost.level) {
                return GhostSkillType.RAGE
            }
        }
        return null
    }
}

/**
 * 软柿子收割策略：全图优先锁死防御最低的舍友快速刷经验滚雪球。
 */
class WeakestFirstGhostStrategy : GhostStrategy {
    override val id = "weakest_hunter"
    override val displayName = "软柿子收割"
    override val description = "优先追击全图门等级最低、火力最薄弱的宿舍，快速叠经验滚雪球。"

    override fun chooseTargetRoom(ghost: GhostStateData, state: GameState): Int? {
        val occupied = state.rooms.filter { room ->
            val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            owner != null && owner.isAlive
        }
        if (occupied.isEmpty()) return null
        return occupied.minByOrNull { room ->
            val turretCount = room.buildings.count { it.type == com.mgss.haunteddorm.game.model.BuildingType.TURRET }
            val crossPenalty = if (room.isCrossfireRoom) 4.5f else 0f
            val retreatPenalty = if (room.id == ghost.lastRetreatedFromRoomId && occupied.size > 1) 14.0f else 0f
            room.door.level * 12f + turretCount * 4f + room.door.hpRatio * 4.0f + crossPenalty + retreatPenalty
        }?.id
    }

    override fun shouldRetreat(ghost: GhostStateData, state: GameState): Boolean = ghost.hpRatio < 0.35f
    override fun shouldResumeHunt(ghost: GhostStateData, state: GameState): Boolean = ghost.hpRatio >= 0.92f

    override fun decideSkill(ghost: GhostStateData, targetRoom: RoomState?, state: GameState): GhostSkillType? {
        if (targetRoom == null) return null
        if (ghost.level >= 3 && ghost.rageCooldown <= 0f && ghost.attackDurationOnCurrentDoor >= 1.5f) {
            return GhostSkillType.RAGE
        }
        if (ghost.level >= 5 && ghost.shockCooldown <= 0f && ghost.hpRatio < 0.6f) {
            return GhostSkillType.SHOCK
        }
        return null
    }
}
