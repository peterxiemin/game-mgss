package com.mgss.haunteddorm.game.strategy

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.SurvivorState
import kotlin.math.abs

/**
 * 舍友可执行的决策动作。
 */
sealed class SurvivorAction {
    data object UpgradeBed : SurvivorAction()
    data object UpgradeDoor : SurvivorAction()
    data class Build(val type: BuildingType, val pos: GridPos) : SurvivorAction()
    data class UpgradeBuilding(val pos: GridPos) : SurvivorAction()
    data class SellBuilding(val pos: GridPos) : SurvivorAction()
    data object UseRepairSkill : SurvivorAction()
    data object None : SurvivorAction()
}

/**
 * 舍友 AI 策略接口（后续新增/修改人类发育与防守策略仅需实现此接口并注册至 StrategyRegistry）。
 */
interface SurvivorStrategy {
    val id: String
    val displayName: String
    val description: String

    fun chooseRoom(survivor: SurvivorState, state: GameState): Int?
    fun decideAction(survivor: SurvivorState, room: RoomState, state: GameState): SurvivorAction
}

internal fun pickBestEmptyTileNearDoor(room: RoomState): GridPos? {
    val empty = room.buildableTiles()
    if (empty.isEmpty()) return null
    return empty.minByOrNull { pos ->
        abs(pos.x - room.door.insidePos.x) + abs(pos.y - room.door.insidePos.y)
    }
}

internal fun pickBestEmptyTileFarFromDoor(room: RoomState): GridPos? {
    val empty = room.buildableTiles()
    if (empty.isEmpty()) return null
    return empty.maxByOrNull { pos ->
        abs(pos.x - room.door.insidePos.x) + abs(pos.y - room.door.insidePos.y)
    }
}

internal fun canAffordBed(survivor: SurvivorState, room: RoomState): Boolean {
    if (room.bedLevel >= 12) return false
    val next = GameBalanceConfig.bedDef(room.bedLevel + 1)
    return room.door.level >= next.requiredDoorLevel &&
        survivor.coins >= next.coinCost &&
        survivor.energy >= next.energyCost
}

internal fun canAffordDoor(survivor: SurvivorState, room: RoomState): Boolean {
    if (room.door.level >= 12) return false
    val next = GameBalanceConfig.doorDef(room.door.level + 1)
    return survivor.coins >= next.coinCost && survivor.energy >= next.energyCost
}

/**
 * 经典均衡策略：前期抢床至 Lv3 + 铺 3~4 座炮台 -> 游戏机电力 -> 维修台 -> 黑科技控场 -> 稳健滚动升级。
 */
class ClassicSurvivorStrategy : SurvivorStrategy {
    override val id = "classic"
    override val displayName = "经典均衡"
    override val description = "优先大房与对开门交叉火力，受击自动升门回满血，稳健兼顾经济与黑科技。"

    override fun chooseRoom(survivor: SurvivorState, state: GameState): Int? {
        val candidates = state.rooms.filter { r ->
            r.ownerSurvivorId == null && state.survivors.none { it.isAlive && it.targetRoomId == r.id && it.id != survivor.id }
        }
        return candidates.maxByOrNull { room ->
            val dist = abs(room.door.outsidePos.x - survivor.x) + abs(room.door.outsidePos.y - survivor.y)
            val crossBonus = if (room.isCrossfireRoom) 10f else 0f
            room.totalFloorCount * 1.4f + crossBonus - dist * 0.7f
        }?.id
    }

    override fun decideAction(survivor: SurvivorState, room: RoomState, state: GameState): SurvivorAction {
        val underAttack = room.door.underAttackTimer > 0f
        if (underAttack && room.door.hpRatio < 0.42f) {
            if (canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor
            if (survivor.repairSkillCooldown <= 0f && room.door.hpRatio < 0.35f) {
                return SurvivorAction.UseRepairSkill
            }
        }

        // 开局抢床 Lv2
        if (room.bedLevel == 1 && canAffordBed(survivor, room)) {
            return SurvivorAction.UpgradeBed
        }

        val turrets = room.buildings.filter { it.type == BuildingType.TURRET }
        // 若正被挠门且无炮台，立刻补低级炮台反打
        if (underAttack && turrets.size < 3 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }

        // 确保门达到 Lv2 并铺 3 座初始炮台
        if (room.door.level < 2 && canAffordDoor(survivor, room)) {
            return SurvivorAction.UpgradeDoor
        }
        if (room.bedLevel == 2 && canAffordBed(survivor, room)) {
            return SurvivorAction.UpgradeBed
        }
        if (turrets.size < 3 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }

        // 核心经济与防线滚雪球：Bed Lv1~3 专心升床与前置门，Lv3 起补 1 座维修台，Lv4 起补游戏机并兼顾防线
        if (room.bedLevel < 3) {
            if (canAffordBed(survivor, room)) return SurvivorAction.UpgradeBed
            val earlyNextBed = GameBalanceConfig.bedDef(room.bedLevel + 1)
            if (room.door.level < earlyNextBed.requiredDoorLevel && canAffordDoor(survivor, room)) {
                return SurvivorAction.UpgradeDoor
            }
            return SurvivorAction.None
        }

        // 维修台（床 Lv3 起建 1 座，Lv6 起最多 2 座）
        val repairs = room.buildings.filter { it.type == BuildingType.REPAIR_STATION }
        val targetRepairs = if (room.bedLevel >= 6) 2 else 1
        if (repairs.size < targetRepairs && survivor.coins >= 64) {
            pickBestEmptyTileFarFromDoor(room)?.let { return SurvivorAction.Build(BuildingType.REPAIR_STATION, it) }
        }

        // 电力前置：床达到 Lv4 补第 1 台游戏机，Lv6 补第 2 台游戏机
        val consoles = room.buildings.filter { it.type == BuildingType.GAME_CONSOLE }
        val targetConsoles = if (room.bedLevel >= 6) 2 else 1
        if (consoles.size < targetConsoles && room.bedLevel >= 4 && survivor.coins >= 200) {
            val empty = pickBestEmptyTileFarFromDoor(room)
            if (empty != null) return SurvivorAction.Build(BuildingType.GAME_CONSOLE, empty)
            if (consoles.isEmpty() && turrets.size > 1) {
                turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
            }
        }

        // 扩充基础炮台至 4 座（床 Lv5 起扩充）
        if (room.bedLevel >= 5 && turrets.size < 4 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }

        // 中高阶阶段：Bed Lv5 以后平衡铺设黑科技与炮台，再滚动升更高阶床与门
        // 矿机（床 Lv6 起补充 1~2 座）
        val mines = room.buildings.filter { it.type == BuildingType.COPPER_MINE }
        val targetMines = if (room.bedLevel >= 7) 2 else 1
        if (mines.size < targetMines && room.bedLevel >= 6 && consoles.isNotEmpty() && survivor.coins >= 128) {
            pickBestEmptyTileFarFromDoor(room)?.let { return SurvivorAction.Build(BuildingType.COPPER_MINE, it) }
        }

        // 若格子已满且尚未建游戏机，卖掉一座最低级炮台腾位
        if (room.buildableTiles().isEmpty() && consoles.isEmpty() && survivor.coins >= 200) {
            turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
        }

        val minTurret = turrets.minByOrNull { it.level }

        // 床 Lv5 起按优先级补齐关键黑科技（保留高性价比控场与增产）
        val techPriority = listOf(
            BuildingType.GOLD_MAGNET,
            BuildingType.ENERGY_SHIELD,
            BuildingType.FROST_TURRET,
            BuildingType.FRIDGE,
            BuildingType.TALISMAN_LAUNCHER,
            BuildingType.HOLY_WATER,
            BuildingType.TESLA_COIL,
            BuildingType.TRAP_NET,
            BuildingType.THORNS,
            BuildingType.ATM,
            BuildingType.BARBED_MINE,
            BuildingType.WATCH_TOWER,
            BuildingType.EMP_JAMMER,
            BuildingType.GUILLOTINE,
            BuildingType.PARTICLE_ACCELERATOR
        )
        if (room.bedLevel >= 5) {
            for (tech in techPriority) {
                if (!room.hasTech(tech)) {
                    val cost = GameBalanceConfig.buildCost(tech, 1)
                    if (survivor.energy >= cost.second && survivor.coins >= cost.first) {
                        val emptyTile = pickBestEmptyTileFarFromDoor(room)
                        if (emptyTile != null) return SurvivorAction.Build(tech, emptyTile)
                        if (turrets.size > 3) {
                            turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
                        }
                    }
                }
            }
        }

        if (canAffordBed(survivor, room)) return SurvivorAction.UpgradeBed
        val nextBed = if (room.bedLevel < 12) GameBalanceConfig.bedDef(room.bedLevel + 1) else null
        if (nextBed != null && room.door.level < nextBed.requiredDoorLevel && canAffordDoor(survivor, room)) {
            return SurvivorAction.UpgradeDoor
        }

        // 后续补足炮台数量与炮台上限升级
        if (turrets.size < 6 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }
        if (minTurret != null && minTurret.level < 12) {
            val nextTurret = GameBalanceConfig.turretDef(minTurret.level + 1)
            if (room.maxConsoleLevel() >= nextTurret.requiredConsoleLevel &&
                survivor.coins >= nextTurret.coinCost && survivor.energy >= nextTurret.energyCost
            ) {
                return SurvivorAction.UpgradeBuilding(minTurret.pos)
            }
        }

        // 升级游戏机、维修台与矿机
        val lowestConsole = consoles.minByOrNull { it.level }
        if (lowestConsole != null && lowestConsole.level < 6) {
            val nextCon = GameBalanceConfig.consoleDef(lowestConsole.level + 1)
            if (survivor.coins >= nextCon.coinCost) {
                return SurvivorAction.UpgradeBuilding(lowestConsole.pos)
            }
        }
        val lowestRepair = repairs.minByOrNull { it.level }
        if (lowestRepair != null && lowestRepair.level < 4) {
            val nextRep = GameBalanceConfig.repairDef(lowestRepair.level + 1)
            if (survivor.coins >= nextRep.coinCost && survivor.energy >= nextRep.energyCost) {
                return SurvivorAction.UpgradeBuilding(lowestRepair.pos)
            }
        }
        val lowestMine = mines.minByOrNull { it.level }
        if (lowestMine != null && lowestMine.level < 4) {
            val nextMine = GameBalanceConfig.mineDef(lowestMine.level + 1)
            if (survivor.coins >= nextMine.coinCost && survivor.energy >= nextMine.energyCost) {
                return SurvivorAction.UpgradeBuilding(lowestMine.pos)
            }
        }

        if (canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor
        return SurvivorAction.None
    }
}

/**
 * 极致贪婪发育流：优先冲床铺等级与矿机，前期少量炮台过渡，中后期依靠超高经济反推。
 */
class GreedyEconomyStrategy : SurvivorStrategy {
    override val id = "greedy"
    override val displayName = "极致贪婪发育"
    override val description = "优先冲刺高级床铺与矿机，高风险高回报，后期经济碾压。"

    override fun chooseRoom(survivor: SurvivorState, state: GameState): Int? {
        val candidates = state.rooms.filter { r ->
            r.ownerSurvivorId == null && state.survivors.none { it.isAlive && it.targetRoomId == r.id && it.id != survivor.id }
        }
        // 偏爱最大格子数的大房
        return candidates.maxByOrNull { r -> r.totalFloorCount * 2f - abs(r.door.outsidePos.x - survivor.x) * 0.3f }?.id
    }

    override fun decideAction(survivor: SurvivorState, room: RoomState, state: GameState): SurvivorAction {
        if (room.door.underAttackTimer > 0f && room.door.hpRatio < 0.40f) {
            if (canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor
            if (survivor.repairSkillCooldown <= 0f) return SurvivorAction.UseRepairSkill
        }
        if (canAffordBed(survivor, room)) return SurvivorAction.UpgradeBed

        val nextBed = if (room.bedLevel < 12) GameBalanceConfig.bedDef(room.bedLevel + 1) else null
        if (nextBed != null && room.door.level < nextBed.requiredDoorLevel && canAffordDoor(survivor, room)) {
            return SurvivorAction.UpgradeDoor
        }

        val turrets = room.buildings.filter { it.type == BuildingType.TURRET }
        if (turrets.size < 2 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }
        val mines = room.buildings.filter { it.type == BuildingType.COPPER_MINE }
        if (mines.size < 2 && survivor.coins >= 128 && room.bedLevel >= 4) {
            pickBestEmptyTileFarFromDoor(room)?.let { return SurvivorAction.Build(BuildingType.COPPER_MINE, it) }
        }
        val consoles = room.buildings.filter { it.type == BuildingType.GAME_CONSOLE }
        if (consoles.size < 2 && survivor.coins >= 200 && room.bedLevel >= 4) {
            val empty = pickBestEmptyTileFarFromDoor(room)
            if (empty != null) return SurvivorAction.Build(BuildingType.GAME_CONSOLE, empty)
            if (turrets.size > 1) turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
        }
        for (tech in listOf(BuildingType.GOLD_MAGNET, BuildingType.ATM, BuildingType.ENERGY_SHIELD, BuildingType.FRIDGE, BuildingType.TESLA_COIL)) {
            if (!room.hasTech(tech)) {
                val cost = GameBalanceConfig.buildCost(tech, 1)
                if (survivor.coins >= cost.first && survivor.energy >= cost.second) {
                    pickBestEmptyTileFarFromDoor(room)?.let { return SurvivorAction.Build(tech, it) }
                }
            }
        }

        val lowestConsole = consoles.minByOrNull { it.level }
        if (lowestConsole != null && lowestConsole.level < 6) {
            val nextCon = GameBalanceConfig.consoleDef(lowestConsole.level + 1)
            if (survivor.coins >= nextCon.coinCost) {
                return SurvivorAction.UpgradeBuilding(lowestConsole.pos)
            }
        }
        val lowestMine = mines.minByOrNull { it.level }
        if (lowestMine != null && lowestMine.level < 4) {
            val nextMine = GameBalanceConfig.mineDef(lowestMine.level + 1)
            if (survivor.coins >= nextMine.coinCost && survivor.energy >= nextMine.energyCost) {
                return SurvivorAction.UpgradeBuilding(lowestMine.pos)
            }
        }

        val minTurret = turrets.minByOrNull { it.level }
        if (minTurret != null && minTurret.level < 12) {
            val next = GameBalanceConfig.turretDef(minTurret.level + 1)
            if (room.maxConsoleLevel() >= next.requiredConsoleLevel &&
                survivor.coins >= next.coinCost && survivor.energy >= next.energyCost
            ) {
                return SurvivorAction.UpgradeBuilding(minTurret.pos)
            }
        }
        return SurvivorAction.None
    }
}

/**
 * 铁桶炮台流：大量低中级炮台 + 满编维修台 + 能量罩/冰箱/倒刺，前期让猛鬼一碰即退。
 */
class FortressDefenseStrategy : SurvivorStrategy {
    override val id = "fortress"
    override val displayName = "铁桶炮台流"
    override val description = "疯狂铺设炮台与维修台，配合能量罩/冰箱/倒刺压制猛鬼发育。"

    override fun chooseRoom(survivor: SurvivorState, state: GameState): Int? {
        val candidates = state.rooms.filter { r ->
            r.ownerSurvivorId == null && state.survivors.none { it.isAlive && it.targetRoomId == r.id && it.id != survivor.id }
        }
        // 偏爱对开门交叉火力房
        return candidates.maxByOrNull { r ->
            (if (r.isCrossfireRoom) 20f else 0f) + r.totalFloorCount - abs(r.door.outsidePos.x - survivor.x) * 0.4f
        }?.id
    }

    override fun decideAction(survivor: SurvivorState, room: RoomState, state: GameState): SurvivorAction {
        if (room.door.underAttackTimer > 0f && room.door.hpRatio < 0.65f) {
            if (canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor
            if (survivor.repairSkillCooldown <= 0f) return SurvivorAction.UseRepairSkill
        }
        if (room.bedLevel < 3 && canAffordBed(survivor, room)) return SurvivorAction.UpgradeBed
        if (room.door.level < 2 && canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor

        val turrets = room.buildings.filter { it.type == BuildingType.TURRET }
        if (turrets.size < 7 && survivor.coins >= 8) {
            pickBestEmptyTileNearDoor(room)?.let { return SurvivorAction.Build(BuildingType.TURRET, it) }
        }
        val repairs = room.buildings.filter { it.type == BuildingType.REPAIR_STATION }
        if (repairs.size < 3 && survivor.coins >= 64) {
            pickBestEmptyTileFarFromDoor(room)?.let { return SurvivorAction.Build(BuildingType.REPAIR_STATION, it) }
        }
        val consoles = room.buildings.filter { it.type == BuildingType.GAME_CONSOLE }
        if (consoles.isEmpty() && survivor.coins >= 200) {
            val empty = pickBestEmptyTileFarFromDoor(room)
            if (empty != null) return SurvivorAction.Build(BuildingType.GAME_CONSOLE, empty)
            if (turrets.size > 3) turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
        }
        for (tech in listOf(
            BuildingType.FROST_TURRET, BuildingType.FRIDGE, BuildingType.HOLY_WATER, BuildingType.TRAP_NET,
            BuildingType.THORNS, BuildingType.TESLA_COIL, BuildingType.ENERGY_SHIELD,
            BuildingType.BARBED_MINE, BuildingType.TALISMAN_LAUNCHER, BuildingType.EMP_JAMMER,
            BuildingType.PARTICLE_ACCELERATOR
        )) {
            if (!room.hasTech(tech)) {
                val cost = GameBalanceConfig.buildCost(tech, 1)
                if (survivor.coins >= cost.first && survivor.energy >= cost.second) {
                    val empty = pickBestEmptyTileFarFromDoor(room)
                    if (empty != null) return SurvivorAction.Build(tech, empty)
                    if (turrets.size > 4) turrets.minByOrNull { it.level }?.let { return SurvivorAction.SellBuilding(it.pos) }
                }
            }
        }
        if (canAffordBed(survivor, room)) return SurvivorAction.UpgradeBed
        val nextBed = if (room.bedLevel < 12) GameBalanceConfig.bedDef(room.bedLevel + 1) else null
        if (nextBed != null && room.door.level < nextBed.requiredDoorLevel && canAffordDoor(survivor, room)) {
            return SurvivorAction.UpgradeDoor
        }
        val lowestConsole = consoles.minByOrNull { it.level }
        if (lowestConsole != null && lowestConsole.level < 6) {
            val nextCon = GameBalanceConfig.consoleDef(lowestConsole.level + 1)
            if (survivor.coins >= nextCon.coinCost) {
                return SurvivorAction.UpgradeBuilding(lowestConsole.pos)
            }
        }
        val lowestRepair = repairs.minByOrNull { it.level }
        if (lowestRepair != null && lowestRepair.level < 4) {
            val nextRep = GameBalanceConfig.repairDef(lowestRepair.level + 1)
            if (survivor.coins >= nextRep.coinCost && survivor.energy >= nextRep.energyCost) {
                return SurvivorAction.UpgradeBuilding(lowestRepair.pos)
            }
        }
        val minTurret = turrets.minByOrNull { it.level }
        if (minTurret != null && minTurret.level < 12) {
            val next = GameBalanceConfig.turretDef(minTurret.level + 1)
            if (room.maxConsoleLevel() >= next.requiredConsoleLevel &&
                survivor.coins >= next.coinCost && survivor.energy >= next.energyCost
            ) {
                return SurvivorAction.UpgradeBuilding(minTurret.pos)
            }
        }
        if (canAffordDoor(survivor, room)) return SurvivorAction.UpgradeDoor
        return SurvivorAction.None
    }
}
