package com.mgss.haunteddorm.game.strategy

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostStateData
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.RoomState

/**
 * 全局规则钩子接口：集中控制经济倍率、伤害倍率、经验倍率与天亮胜利时长。
 */
interface GameRulesPolicy {
    val id: String
    val displayName: String
    val description: String
    val survivalVictorySeconds: Float

    fun computeBedIncome(room: RoomState, state: GameState): Int
    fun computeTurretDamage(baseDamage: Float, metaBonuses: MetaBonuses): Float
    fun computeGhostXpGain(baseXp: Float, state: GameState): Float
}

class ClassicRulesPolicy : GameRulesPolicy {
    override val id = "classic_rules"
    override val displayName = "经典标准规则"
    override val description = "100% 经典数值倍率，存活满 360 秒天亮或击杀猛鬼即获胜。"
    override val survivalVictorySeconds = GameBalanceConfig.SURVIVAL_VICTORY_SECONDS

    override fun computeBedIncome(room: RoomState, state: GameState): Int =
        GameBalanceConfig.bedDef(room.bedLevel).coinPerSec

    override fun computeTurretDamage(baseDamage: Float, metaBonuses: MetaBonuses): Float =
        baseDamage * metaBonuses.turretDamageMultiplier

    override fun computeGhostXpGain(baseXp: Float, state: GameState): Float = baseXp
}

class TurboRulesPolicy : GameRulesPolicy {
    override val id = "turbo_rules"
    override val displayName = "高能快节奏 2x"
    override val description = "经济产出翻倍、猛鬼成长加快 35%，180 秒天亮决战。"
    override val survivalVictorySeconds = 180f

    override fun computeBedIncome(room: RoomState, state: GameState): Int =
        GameBalanceConfig.bedDef(room.bedLevel).coinPerSec * 2

    override fun computeTurretDamage(baseDamage: Float, metaBonuses: MetaBonuses): Float =
        baseDamage * metaBonuses.turretDamageMultiplier * 1.15f

    override fun computeGhostXpGain(baseXp: Float, state: GameState): Float = baseXp * 1.35f
}
