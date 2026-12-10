package com.mgss.haunteddorm.game.config

import com.mgss.haunteddorm.game.model.BuildingType

/**
 * 《猛鬼宿舍》全局数值平衡配置表。
 * 后续调整任何经济曲线、建筑属性、猛鬼成长或规则常数，仅需修改此文件。
 */
object GameBalanceConfig {

    // ---- 全局对局常数 ----
    const val COUNTDOWN_SECONDS = 30f
    const val ALL_IN_BED_FAST_COUNTDOWN = 3f
    const val SURVIVAL_VICTORY_SECONDS = 360f
    const val PLAYER_WALK_SPEED = 4.6f
    const val AI_WALK_SPEED = 4.3f
    const val SELL_REFUND_RATIO = 0.5f

    // 玩家应急维修技能
    const val EMERGENCY_REPAIR_DURATION = 3f
    const val EMERGENCY_REPAIR_TOTAL_HEAL_RATIO = 0.50f
    const val EMERGENCY_REPAIR_COOLDOWN = 30f

    // 猛鬼行为阈值常数
    const val GHOST_BASE_MOVE_SPEED = 3.35f
    const val GHOST_RETREAT_SPEED_MULT = 1.45f
    const val GHOST_RETREAT_DMG_REDUCTION = 0.60f
    const val GHOST_PASSIVE_XP_RATIO_PER_SEC = 0.015f
    const val GHOST_RETREAT_HEAL_PER_SEC_RATIO = 0.14f
    const val GHOST_LEVEL_UP_HEAL_RATIO = 0.30f
    const val GHOST_RAGE_UNLOCK_LEVEL = 3
    const val GHOST_SHOCK_UNLOCK_LEVEL = 5
    const val GHOST_RAGE_DURATION = 4.0f
    const val GHOST_RAGE_COOLDOWN = 22.0f
    const val GHOST_RAGE_ATK_MULT = 1.35f
    const val GHOST_RAGE_SPEED_MULT = 1.35f
    const val GHOST_SHOCK_COOLDOWN = 24.0f
    const val GHOST_SHOCK_TURRET_DISABLE_SEC = 2.5f
    const val GHOST_SHOCK_RANGE_TILES = 6.0f

    // ---- 等级定义数据结构 ----
    data class BedLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val coinPerSec: Int,
        val requiredDoorLevel: Int
    )

    data class DoorLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val maxHp: Float,
        val tierColorHex: Long
    )

    data class TurretLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val damage: Float,
        val rangeTiles: Float,
        val fireInterval: Float,
        val requiredConsoleLevel: Int
    )

    data class ConsoleLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val energyPerSec: Int
    )

    data class RepairLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val healPercentPerSec: Float
    )

    data class MineLevelDef(
        val level: Int,
        val name: String,
        val coinCost: Int,
        val energyCost: Int,
        val coinPerSec: Int
    )

    data class TechBuildingDef(
        val type: BuildingType,
        val coinCost: Int,
        val energyCost: Int,
        val cooldownSec: Float
    )

    data class GhostLevelDef(
        val level: Int,
        val maxHp: Float,
        val atk: Float,
        val xpToNext: Float,
        val xpPerHit: Float,
        val moveSpeedBonus: Float
    )

    // ---- 1. 床 Lv1–Lv12（经济加速倍增，受门前置等级约束） ----
    val BED_LEVELS: List<BedLevelDef> = listOf(
        BedLevelDef(1, "发霉小床", 0, 0, 2, 1),
        BedLevelDef(2, "湿冷小床", 25, 0, 4, 1),
        BedLevelDef(3, "破旧小床", 50, 0, 8, 2),
        BedLevelDef(4, "舒适小床", 100, 0, 16, 3),
        BedLevelDef(5, "软绵小床", 200, 0, 32, 4),
        BedLevelDef(6, "豪华大床", 400, 0, 64, 5),
        BedLevelDef(7, "黄金床", 800, 16, 128, 6),
        BedLevelDef(8, "钻石床", 1600, 64, 256, 7),
        BedLevelDef(9, "梦幻床", 3200, 128, 512, 8),
        BedLevelDef(10, "极光床", 6400, 256, 1024, 9),
        BedLevelDef(11, "星耀床", 12800, 512, 2048, 10),
        BedLevelDef(12, "圣光床", 25600, 1024, 4096, 11)
    )

    // ---- 2. 宿舍门 Lv1–Lv12（血量加厚抗压，升级即回满血） ----
    val DOOR_LEVELS: List<DoorLevelDef> = listOf(
        DoorLevelDef(1, "普通木门", 0, 0, 220f, 0xFFA1887F),
        DoorLevelDef(2, "破旧木门", 16, 0, 440f, 0xFF8D6E63),
        DoorLevelDef(3, "坚固木门", 32, 0, 880f, 0xFF795548),
        DoorLevelDef(4, "铁门 I", 64, 0, 1760f, 0xFF90A4AE),
        DoorLevelDef(5, "铁门 II", 128, 0, 3520f, 0xFF78909C),
        DoorLevelDef(6, "铁门 III", 256, 16, 7040f, 0xFF607D8B),
        DoorLevelDef(7, "钢门 I", 512, 32, 14080f, 0xFF40C4FF),
        DoorLevelDef(8, "钢门 II", 1024, 64, 28160f, 0xFF29B6F6),
        DoorLevelDef(9, "钢门 III", 2048, 128, 56320f, 0xFF0288D1),
        DoorLevelDef(10, "振金门 I", 4096, 256, 112640f, 0xFFB388FF),
        DoorLevelDef(11, "振金门 II", 8192, 512, 225280f, 0xFF9C4DFF),
        DoorLevelDef(12, "圣光神门", 16384, 1024, 450560f, 0xFFFFD54F)
    )

    // ---- 3. 炮台 Lv1–Lv12（前期易防守退鬼，Lv5+ 需游戏机前置） ----
    val TURRET_LEVELS: List<TurretLevelDef> = listOf(
        TurretLevelDef(1, "扫帚炮台", 8, 0, 7f, 4.0f, 0.90f, 0),
        TurretLevelDef(2, "铲铲炮台", 16, 0, 14f, 4.3f, 0.86f, 0),
        TurretLevelDef(3, "鱼叉炮台", 32, 0, 28f, 4.6f, 0.83f, 0),
        TurretLevelDef(4, "喷射水枪", 64, 0, 56f, 5.0f, 0.80f, 0),
        TurretLevelDef(5, "高压水枪", 256, 0, 112f, 5.4f, 0.76f, 1),
        TurretLevelDef(6, "气泡发射器", 512, 16, 224f, 5.8f, 0.73f, 1),
        TurretLevelDef(7, "魔力气泡机", 1024, 32, 448f, 6.2f, 0.70f, 2),
        TurretLevelDef(8, "激光发射器", 2048, 64, 896f, 6.6f, 0.67f, 2),
        TurretLevelDef(9, "圣光炮台", 4096, 128, 1792f, 7.0f, 0.64f, 3),
        TurretLevelDef(10, "粒子炮", 8192, 256, 3584f, 7.4f, 0.61f, 4),
        TurretLevelDef(11, "等离子炮", 16384, 512, 7168f, 7.8f, 0.58f, 5),
        TurretLevelDef(12, "终极湮灭炮", 32768, 1024, 14336f, 8.2f, 0.55f, 6)
    )

    // ---- 4. 游戏机 Lv1–Lv6（电力来源） ----
    val CONSOLE_LEVELS: List<ConsoleLevelDef> = listOf(
        ConsoleLevelDef(1, "旧游戏机", 200, 0, 1),
        ConsoleLevelDef(2, "像素街机", 400, 0, 2),
        ConsoleLevelDef(3, "VR 主机", 800, 0, 4),
        ConsoleLevelDef(4, "量子终端", 1600, 0, 8),
        ConsoleLevelDef(5, "超算矩阵", 3200, 0, 16),
        ConsoleLevelDef(6, "聚变核心", 6400, 0, 32)
    )

    // ---- 5. 维修台 Lv1–Lv4（自动修门，单房最多 4 座） ----
    val REPAIR_LEVELS: List<RepairLevelDef> = listOf(
        RepairLevelDef(1, "基础维修台", 64, 0, 0.02f),
        RepairLevelDef(2, "精密维修台", 128, 8, 0.03f),
        RepairLevelDef(3, "纳米维修台", 256, 32, 0.04f),
        RepairLevelDef(4, "圣光维修台", 512, 64, 0.05f)
    )

    // ---- 6. 矿机 Lv1–Lv4（额外金币产线，单房最多 4 座） ----
    val MINE_LEVELS: List<MineLevelDef> = listOf(
        MineLevelDef(1, "铜矿机", 128, 0, 8),
        MineLevelDef(2, "银矿机", 256, 16, 16),
        MineLevelDef(3, "金矿机", 512, 64, 32),
        MineLevelDef(4, "钻石矿机", 1024, 128, 64)
    )

    // ---- 7. 15 种黑科技道具配置 ----
    val TECH_DEFS: Map<BuildingType, TechBuildingDef> = mapOf(
        BuildingType.ENERGY_SHIELD to TechBuildingDef(BuildingType.ENERGY_SHIELD, 0, 64, 25f),
        BuildingType.FRIDGE to TechBuildingDef(BuildingType.FRIDGE, 0, 32, 0f),
        BuildingType.TALISMAN_LAUNCHER to TechBuildingDef(BuildingType.TALISMAN_LAUNCHER, 0, 64, 20f),
        BuildingType.ATM to TechBuildingDef(BuildingType.ATM, 0, 64, 0f),
        BuildingType.TRAP_NET to TechBuildingDef(BuildingType.TRAP_NET, 0, 30, 18f),
        BuildingType.THORNS to TechBuildingDef(BuildingType.THORNS, 0, 50, 0f),
        BuildingType.GUILLOTINE to TechBuildingDef(BuildingType.GUILLOTINE, 0, 128, 20f),
        BuildingType.WATCH_TOWER to TechBuildingDef(BuildingType.WATCH_TOWER, 0, 48, 0f),
        BuildingType.PARTICLE_ACCELERATOR to TechBuildingDef(BuildingType.PARTICLE_ACCELERATOR, 0, 256, 0f),
        BuildingType.HOLY_WATER to TechBuildingDef(BuildingType.HOLY_WATER, 0, 40, 15f),
        BuildingType.FROST_TURRET to TechBuildingDef(BuildingType.FROST_TURRET, 160, 16, 1.3f),
        BuildingType.TESLA_COIL to TechBuildingDef(BuildingType.TESLA_COIL, 256, 32, 1.4f),
        BuildingType.GOLD_MAGNET to TechBuildingDef(BuildingType.GOLD_MAGNET, 128, 16, 0f),
        BuildingType.EMP_JAMMER to TechBuildingDef(BuildingType.EMP_JAMMER, 0, 96, 0f),
        BuildingType.BARBED_MINE to TechBuildingDef(BuildingType.BARBED_MINE, 80, 16, 25f)
    )

    // ---- 8. 猛鬼（猎梦者）Lv1–Lv12 平滑成长曲线 ----
    val GHOST_LEVELS: List<GhostLevelDef> = listOf(
        GhostLevelDef(1, 340f, 10f, 175f, 10f, 0.00f),
        GhostLevelDef(2, 680f, 20f, 290f, 16f, 0.12f),
        GhostLevelDef(3, 1380f, 38f, 490f, 24f, 0.24f),
        GhostLevelDef(4, 2800f, 70f, 840f, 34f, 0.36f),
        GhostLevelDef(5, 5600f, 132f, 1450f, 48f, 0.48f),
        GhostLevelDef(6, 11200f, 245f, 2500f, 68f, 0.60f),
        GhostLevelDef(7, 22400f, 450f, 4300f, 96f, 0.72f),
        GhostLevelDef(8, 44800f, 830f, 7400f, 135f, 0.84f),
        GhostLevelDef(9, 88000f, 1520f, 12800f, 190f, 0.96f),
        GhostLevelDef(10, 170000f, 2800f, 22000f, 270f, 1.08f),
        GhostLevelDef(11, 325000f, 5100f, 38000f, 380f, 1.20f),
        GhostLevelDef(12, 600000f, 9200f, 999999f, 500f, 1.32f)
    )

    fun bedDef(level: Int): BedLevelDef = BED_LEVELS[(level - 1).coerceIn(0, BED_LEVELS.lastIndex)]
    fun doorDef(level: Int): DoorLevelDef = DOOR_LEVELS[(level - 1).coerceIn(0, DOOR_LEVELS.lastIndex)]
    fun turretDef(level: Int): TurretLevelDef = TURRET_LEVELS[(level - 1).coerceIn(0, TURRET_LEVELS.lastIndex)]
    fun consoleDef(level: Int): ConsoleLevelDef = CONSOLE_LEVELS[(level - 1).coerceIn(0, CONSOLE_LEVELS.lastIndex)]
    fun repairDef(level: Int): RepairLevelDef = REPAIR_LEVELS[(level - 1).coerceIn(0, REPAIR_LEVELS.lastIndex)]
    fun mineDef(level: Int): MineLevelDef = MINE_LEVELS[(level - 1).coerceIn(0, MINE_LEVELS.lastIndex)]
    fun ghostDef(level: Int): GhostLevelDef = GHOST_LEVELS[(level - 1).coerceIn(0, GHOST_LEVELS.lastIndex)]

    fun buildCost(type: BuildingType, level: Int = 1, energyCostMult: Float = 1f): Pair<Int, Int> {
        val (coins, rawEnergy) = when (type) {
            BuildingType.BED -> bedDef(level).let { it.coinCost to it.energyCost }
            BuildingType.DOOR -> doorDef(level).let { it.coinCost to it.energyCost }
            BuildingType.TURRET -> turretDef(level).let { it.coinCost to it.energyCost }
            BuildingType.GAME_CONSOLE -> consoleDef(level).let { it.coinCost to it.energyCost }
            BuildingType.REPAIR_STATION -> repairDef(level).let { it.coinCost to it.energyCost }
            BuildingType.COPPER_MINE -> mineDef(level).let { it.coinCost to it.energyCost }
            else -> TECH_DEFS[type]?.let { it.coinCost to it.energyCost } ?: (0 to 0)
        }
        val effectiveMult = if (type.category == com.mgss.haunteddorm.game.model.BuildingCategory.TECH) energyCostMult else 1f
        val adjustedEnergy = if (rawEnergy == 0) 0 else kotlin.math.max(1, (rawEnergy * effectiveMult).toInt())
        return coins to adjustedEnergy
    }
}
