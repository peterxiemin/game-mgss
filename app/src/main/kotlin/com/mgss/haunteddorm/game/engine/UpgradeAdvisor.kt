package com.mgss.haunteddorm.game.engine

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.model.BuildingInstance
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.RoomState
import kotlin.math.floor
import kotlin.math.max

/**
 * 建筑/道具当前升级资格与不可继续升级的原因说明（引擎与 UI 共用）。
 */
sealed class UpgradeStatus {
    data class Available(
        val nextLevel: Int,
        val nextName: String,
        val coinCost: Int,
        val energyCost: Int
    ) : UpgradeStatus()

    data object MaxLevel : UpgradeStatus()
    data object DoorBroken : UpgradeStatus()
    data class RequiresDoor(val requiredDoorLevel: Int) : UpgradeStatus()
    data class RequiresConsole(val requiredConsoleLevel: Int) : UpgradeStatus()
    data class InsufficientResources(val missingCoins: Int, val missingEnergy: Int) : UpgradeStatus()

    val canUpgrade: Boolean get() = this is Available

    fun reasonText(): String = when (this) {
        is Available -> {
            val cost = when {
                coinCost > 0 && energyCost > 0 -> "$coinCost 金币 + $energyCost 电力"
                energyCost > 0 -> "$energyCost 电力"
                else -> "$coinCost 金币"
            }
            "可升至 Lv.$nextLevel（$nextName），消耗 $cost"
        }
        MaxLevel -> "已达最高等级，无法继续升级"
        DoorBroken -> "房门已破损，无法升级"
        is RequiresDoor -> "前置条件未满足：需将宿舍门升至 Lv.$requiredDoorLevel"
        is RequiresConsole -> "前置条件未满足：需房间内拥有 Lv.$requiredConsoleLevel 游戏机"
        is InsufficientResources -> when {
            missingCoins > 0 && missingEnergy > 0 -> "资源不足：还差 $missingCoins 金币、$missingEnergy 电力"
            missingCoins > 0 -> "金币不足：还差 $missingCoins 金币"
            else -> "电力不足：还差 $missingEnergy 电力"
        }
    }

    fun shortCloseTag(): String = when (this) {
        is Available -> "可继续升级"
        MaxLevel -> "已满级"
        DoorBroken -> "房门已破损"
        is RequiresDoor -> "需门 Lv.$requiredDoorLevel"
        is RequiresConsole -> "需游戏机 Lv.$requiredConsoleLevel"
        is InsufficientResources -> when {
            missingCoins > 0 && missingEnergy > 0 -> "金币与电力不足"
            missingCoins > 0 -> "金币不足"
            else -> "电力不足"
        }
    }
}

object UpgradeAdvisor {

    fun checkBed(room: RoomState, coins: Double, energy: Double): UpgradeStatus {
        if (room.bedLevel >= BuildingType.BED.maxLevel) return UpgradeStatus.MaxLevel
        val nextLevel = room.bedLevel + 1
        val next = GameBalanceConfig.bedDef(nextLevel)
        if (room.door.level < next.requiredDoorLevel) {
            return UpgradeStatus.RequiresDoor(next.requiredDoorLevel)
        }
        return checkCost(
            nextLevel = nextLevel,
            nextName = next.name,
            coinCost = next.coinCost,
            energyCost = next.energyCost,
            coins = coins,
            energy = energy
        )
    }

    fun checkDoor(room: RoomState, coins: Double, energy: Double): UpgradeStatus {
        if (room.door.isBroken) return UpgradeStatus.DoorBroken
        if (room.door.level >= BuildingType.DOOR.maxLevel) return UpgradeStatus.MaxLevel
        val nextLevel = room.door.level + 1
        val next = GameBalanceConfig.doorDef(nextLevel)
        return checkCost(
            nextLevel = nextLevel,
            nextName = next.name,
            coinCost = next.coinCost,
            energyCost = next.energyCost,
            coins = coins,
            energy = energy
        )
    }

    fun checkBuilding(
        room: RoomState,
        building: BuildingInstance,
        coins: Double,
        energy: Double,
        energyMult: Float = 1f
    ): UpgradeStatus {
        if (building.level >= building.type.maxLevel) return UpgradeStatus.MaxLevel
        val nextLevel = building.level + 1
        if (building.type == BuildingType.TURRET) {
            val requiredConsole = GameBalanceConfig.turretDef(nextLevel).requiredConsoleLevel
            if (room.maxConsoleLevel() < requiredConsole) {
                return UpgradeStatus.RequiresConsole(requiredConsole)
            }
        }
        val (coinCost, energyCost) = GameBalanceConfig.buildCost(building.type, nextLevel, energyMult)
        val nextName = when (building.type) {
            BuildingType.TURRET -> GameBalanceConfig.turretDef(nextLevel).name
            BuildingType.GAME_CONSOLE -> GameBalanceConfig.consoleDef(nextLevel).name
            BuildingType.REPAIR_STATION -> GameBalanceConfig.repairDef(nextLevel).name
            BuildingType.COPPER_MINE -> GameBalanceConfig.mineDef(nextLevel).name
            else -> "${building.type.displayName} Lv.$nextLevel"
        }
        return checkCost(
            nextLevel = nextLevel,
            nextName = nextName,
            coinCost = coinCost,
            energyCost = energyCost,
            coins = coins,
            energy = energy
        )
    }

    fun summarizeRoomUpgradeable(
        room: RoomState,
        coins: Double,
        energy: Double,
        energyMult: Float = 1f
    ): List<String> {
        val labels = mutableListOf<String>()
        if (checkBed(room, coins, energy).canUpgrade) {
            labels.add("床")
        }
        if (checkDoor(room, coins, energy).canUpgrade) {
            labels.add("宿舍门")
        }
        val countsByType = linkedMapOf<BuildingType, Int>()
        for (b in room.buildings) {
            if (b.type.maxLevel > 1 && checkBuilding(room, b, coins, energy, energyMult).canUpgrade) {
                countsByType[b.type] = (countsByType[b.type] ?: 0) + 1
            }
        }
        for ((type, count) in countsByType) {
            labels.add(if (count > 1) "${type.displayName}×$count" else type.displayName)
        }
        return labels
    }

    private fun checkCost(
        nextLevel: Int,
        nextName: String,
        coinCost: Int,
        energyCost: Int,
        coins: Double,
        energy: Double
    ): UpgradeStatus {
        if (coins >= coinCost && energy >= energyCost) {
            return UpgradeStatus.Available(
                nextLevel = nextLevel,
                nextName = nextName,
                coinCost = coinCost,
                energyCost = energyCost
            )
        }
        val missingCoins = if (coins < coinCost) max(1, coinCost - floor(coins).toInt()) else 0
        val missingEnergy = if (energy < energyCost) max(1, energyCost - floor(energy).toInt()) else 0
        return UpgradeStatus.InsufficientResources(
            missingCoins = missingCoins,
            missingEnergy = missingEnergy
        )
    }
}
