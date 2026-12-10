package com.mgss.haunteddorm.game.model

/**
 * 地图网格基础类型
 */
enum class TileType {
    VOID,
    WALL,
    CORRIDOR,
    ROOM_FLOOR,
    DOOR,
    BED,
    GHOST_SPAWN
}

/**
 * 房门朝向（决定门贴图旋转及外侧/内侧相邻格）
 */
enum class DoorSide {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

/**
 * 宿舍几何形状族（确保 16 间宿舍包含多种异形多联骨牌结构，非单调矩形）
 */
enum class RoomShapeType(val displayName: String) {
    U_CONCAVE("凹字三面火力房"),
    L_SHAPE("L型转角房"),
    T_SHAPE("T型凸字房"),
    NARROW_STRIP("狭长条形房"),
    Z_SHAPE("Z型折角房"),
    STEPPED_LARGE("阶梯S级大房"),
    CORNER_COMPACT("角落紧凑房")
}

/**
 * 21 种经典建筑与黑科技道具（含图标符号与详情说明）
 */
enum class BuildingType(
    val displayName: String,
    val iconSymbol: String,
    val category: BuildingCategory,
    val shortDesc: String,
    val maxPerRoom: Int,
    val maxLevel: Int
) {
    // 核心自带建筑
    BED("床", "🛏", BuildingCategory.CORE, "每秒自动产出金币", 1, 12),
    DOOR("宿舍门", "🚪", BuildingCategory.CORE, "阻挡猛鬼，每次升级回满血", 1, 12),

    // 基础设施 (4)
    TURRET("炮台", "🔫", BuildingCategory.BASIC, "自动锁定并炮击射程内猛鬼", 20, 12),
    GAME_CONSOLE("游戏机", "🕹", BuildingCategory.BASIC, "持续产出电力解锁高阶科技", 8, 6),
    REPAIR_STATION("维修台", "🔧", BuildingCategory.BASIC, "持续百分比自动维修房门", 4, 4),
    COPPER_MINE("矿机", "⛏", BuildingCategory.BASIC, "额外自动产出高额金币", 4, 4),

    // 黑科技 / 高科技道具 (15)
    ENERGY_SHIELD("能量罩", "🛡", BuildingCategory.TECH, "门低于30%血触发3s无敌护盾", 1, 1),
    FRIDGE("冰箱", "❄", BuildingCategory.TECH, "降低攻门猛鬼25%攻击速度", 1, 1),
    TALISMAN_LAUNCHER("符咒弹射器", "🧿", BuildingCategory.TECH, "打断猛鬼狂暴/震撼并眩晕3s", 1, 1),
    ATM("取款机", "💰", BuildingCategory.TECH, "本房炮台命中猛鬼额外偷取金币", 1, 1),
    TRAP_NET("诱捕器", "🕸", BuildingCategory.TECH, "猛鬼残血撤退时定身2.5s", 1, 1),
    THORNS("倒刺", "🌵", BuildingCategory.TECH, "猛鬼攻门每秒受1%最大生命反伤", 1, 1),
    GUILLOTINE("断头台", "⚔", BuildingCategory.TECH, "猛鬼低于20%血直接斩杀10%最大生命", 1, 1),
    WATCH_TOWER("瞭望台", "🔭", BuildingCategory.TECH, "本房所有炮台射程+30%", 1, 1),
    PARTICLE_ACCELERATOR("粒子加速器", "⚛", BuildingCategory.TECH, "本房所有炮台攻速+40%", 1, 1),
    HOLY_WATER("圣水瓶", "💧", BuildingCategory.TECH, "门低于75%血自动回25%血并减速猛鬼1.5s", 1, 1),
    FROST_TURRET("寒冰塔", "🧊", BuildingCategory.TECH, "发射冰霜弹造成伤害并减速猛鬼30%(2.5s)", 1, 1),
    TESLA_COIL("电磁线圈", "⚡", BuildingCategory.TECH, "释放连锁电弧造成4%当前生命高额电击伤", 1, 1),
    GOLD_MAGNET("聚宝盆", "🧲", BuildingCategory.TECH, "本房床铺与矿机每秒金币产出+35%", 1, 1),
    EMP_JAMMER("干扰塔", "📡", BuildingCategory.TECH, "免疫猛鬼震撼瘫痪，本房炮台暴击率+20%", 1, 1),
    BARBED_MINE("震撼地雷", "💣", BuildingCategory.TECH, "门低于15%血引爆，炸掉猛鬼12%血并眩晕2s", 1, 1);

    companion object {
        val BUILDABLE_BASIC: List<BuildingType> = listOf(TURRET, GAME_CONSOLE, REPAIR_STATION, COPPER_MINE)
        val BUILDABLE_TECH: List<BuildingType> = listOf(
            ENERGY_SHIELD, FRIDGE, TALISMAN_LAUNCHER, ATM, TRAP_NET,
            THORNS, GUILLOTINE, WATCH_TOWER, PARTICLE_ACCELERATOR,
            HOLY_WATER, FROST_TURRET, TESLA_COIL, GOLD_MAGNET, EMP_JAMMER, BARBED_MINE
        )
    }
}

enum class BuildingCategory {
    CORE,
    BASIC,
    TECH
}

enum class PlayerRole {
    SURVIVOR,
    GHOST,
    SPECTATOR
}

enum class GamePhase {
    COUNTDOWN,
    PLAYING,
    VICTORY,
    DEFEAT
}

enum class GhostState(val label: String) {
    WAITING("等待入场"),
    PATROLLING("巡逻搜寻"),
    MOVING_TO_DOOR("前往宿舍门"),
    ATTACKING_DOOR("正在破门"),
    ENTERING_ROOM("闯入宿舍"),
    CHASING_OUTSIDE("追击走廊玩家"),
    RETREATING("残血撤退"),
    HEALING("祭坛回血"),
    STUNNED("被控中"),
    DEAD("已被击杀")
}

enum class GhostSkillType(val displayName: String) {
    RAGE("猛鬼狂暴"),
    SHOCK("猛鬼震撼")
}

data class GridPos(val x: Int, val y: Int) {
    fun manhattanTo(other: GridPos): Int = kotlin.math.abs(x - other.x) + kotlin.math.abs(y - other.y)
}
