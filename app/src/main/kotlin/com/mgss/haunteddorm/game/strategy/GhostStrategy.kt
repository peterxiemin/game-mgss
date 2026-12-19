package com.mgss.haunteddorm.game.strategy

import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostStateData
import com.mgss.haunteddorm.game.model.RoomState
import kotlin.math.hypot
import kotlin.math.exp
import kotlin.random.Random

/**
 * 猛鬼（猎梦者）AI 策略接口。
 * 后续修改猛鬼选目标逻辑、残血撤退阈值、技能释放策略只需实现此接口并注册到 StrategyRegistry。
 */
interface GhostStrategy {
    val id: String
    val displayName: String
    val description: String

    fun chooseTargetRoom(ghost: GhostStateData, state: GameState, random: Random): Int?
    fun shouldRetreat(ghost: GhostStateData, state: GameState): Boolean
    fun shouldResumeHunt(ghost: GhostStateData, state: GameState): Boolean
    fun decideSkill(ghost: GhostStateData, targetRoom: RoomState?, state: GameState): GhostSkillType?
}

// 每次开始狩猎只抽一次。排除刚离开的房间，降低前一个目标的权重。
private fun pickRoom(ghost: GhostStateData, state: GameState, random: Random, cost: (RoomState) -> Float): Int? {
    val occupied = state.rooms.filter { room ->
        state.survivors.any { it.id == room.ownerSurvivorId && it.isAlive }
    }
    if (occupied.size <= 1) return occupied.firstOrNull()?.id
    val candidates = occupied.filter { it.id != ghost.lastSiegeRoomId }
    val costs = candidates.map(cost)
    val best = costs.min()
    val weights = costs.mapIndexed { index, score ->
        // 保留少量最低权重，让远端和高防宿舍仍有机会被选中，同时保持合理狩猎压迫感。
        val weight = 0.08f + 0.92f * exp((best - score) / 5.5f)
        if (candidates[index].id == ghost.previousSiegeRoomId) weight * 0.28f else weight
    }
    var draw = random.nextFloat() * weights.sum()
    for (i in candidates.indices) {
        draw -= weights[i]
        if (draw < 0f) return candidates[i].id
    }
    return candidates.last().id
}

/**
 * 经典猎梦者策略：综合考虑距离与门血量/等级，避免撤退后立刻回头送死，血量低于 35% 撤退回血至 95%。
 */
class ClassicGhostStrategy : GhostStrategy {
    override val id = "classic_ghost"
    override val displayName = "经典猎梦"
    override val description = "随机猎袭，偏好近处和弱门，久攻不下会转移，残血回祭坛。"

    override fun chooseTargetRoom(ghost: GhostStateData, state: GameState, random: Random): Int? {
        return pickRoom(ghost, state, random) { room ->
            val dist = hypot((room.door.outsidePos.x - ghost.x).toDouble(), (room.door.outsidePos.y - ghost.y).toDouble()).toFloat()
            val doorPenalty = room.door.level * 5.5f + room.door.hpRatio * 4.0f
            val crossPenalty = if (room.isCrossfireRoom) 4.0f else 0f
            dist + doorPenalty + crossPenalty
        }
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
 * 软柿子收割策略：全图倾向追击防御最低的舍友快速刷经验滚雪球。
 */
class WeakestFirstGhostStrategy : GhostStrategy {
    override val id = "weakest_hunter"
    override val displayName = "软柿子收割"
    override val description = "随机追击，偏好门等级低、火力薄弱的宿舍，快速叠经验滚雪球。"

    override fun chooseTargetRoom(ghost: GhostStateData, state: GameState, random: Random): Int? {
        return pickRoom(ghost, state, random) { room ->
            val turretCount = room.buildings.count { it.type == com.mgss.haunteddorm.game.model.BuildingType.TURRET }
            val crossPenalty = if (room.isCrossfireRoom) 4.5f else 0f
            room.door.level * 12f + turretCount * 4f + room.door.hpRatio * 4.0f + crossPenalty
        }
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
