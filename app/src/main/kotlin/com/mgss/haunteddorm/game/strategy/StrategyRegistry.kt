package com.mgss.haunteddorm.game.strategy

/**
 * 策略集中注册表。
 * 后续新增自定义的 SurvivorStrategy / GhostStrategy / GameRulesPolicy 后，
 * 只需添加到对应列表即可在大厅「策略配置」面板直接选用。
 */
object StrategyRegistry {

    val survivorStrategies: List<SurvivorStrategy> = listOf(
        ClassicSurvivorStrategy(),
        GreedyEconomyStrategy(),
        FortressDefenseStrategy()
    )

    val ghostStrategies: List<GhostStrategy> = listOf(
        ClassicGhostStrategy(),
        WeakestFirstGhostStrategy()
    )

    val rulesPolicies: List<GameRulesPolicy> = listOf(
        ClassicRulesPolicy(),
        TurboRulesPolicy()
    )

    fun getSurvivorStrategy(id: String): SurvivorStrategy =
        survivorStrategies.firstOrNull { it.id == id } ?: survivorStrategies.first()

    fun getGhostStrategy(id: String): GhostStrategy =
        ghostStrategies.firstOrNull { it.id == id } ?: ghostStrategies.first()

    fun getRulesPolicy(id: String): GameRulesPolicy =
        rulesPolicies.firstOrNull { it.id == id } ?: rulesPolicies.first()
}
