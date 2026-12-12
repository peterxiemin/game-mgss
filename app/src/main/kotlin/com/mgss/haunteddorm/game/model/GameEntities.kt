package com.mgss.haunteddorm.game.model

data class BuildingInstance(
    val id: Int,
    val type: BuildingType,
    val gridX: Int,
    val gridY: Int,
    var level: Int = 1,
    val roomId: Int,
    var cooldownTimer: Float = 0f,
    var angleRad: Float = 0f,
    var disabledTimer: Float = 0f,
    var lastFireElapsed: Float = -10f
) {
    val pos: GridPos get() = GridPos(gridX, gridY)
}

data class DoorState(
    val doorTile: GridPos,
    val doorSide: DoorSide,
    val outsidePos: GridPos,
    val insidePos: GridPos,
    var level: Int = 1,
    var hp: Float = 120f,
    var maxHp: Float = 120f,
    var isClosed: Boolean = false,
    var isBroken: Boolean = false,
    var shieldTimer: Float = 0f,
    var shieldCooldown: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var shakeTimer: Float = 0f,
    var underAttackTimer: Float = 0f
) {
    val hpRatio: Float get() = if (maxHp > 0f) (hp / maxHp).coerceIn(0f, 1f) else 0f
}

data class WallSegment(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int
)

data class RoomState(
    val id: Int,
    val label: String,
    val shapeType: RoomShapeType,
    val floorTiles: Set<GridPos>,
    val door: DoorState,
    val bedPos: GridPos,
    var bedLevel: Int = 1,
    var ownerSurvivorId: Int? = null,
    val buildings: MutableList<BuildingInstance> = mutableListOf(),
    val isCrossfireRoom: Boolean = false,
    var emergencyRepairRemaining: Float = 0f,
    val wallSegments: List<WallSegment> = emptyList(),
    val minX: Int = floorTiles.minOfOrNull { it.x } ?: 0,
    val minY: Int = floorTiles.minOfOrNull { it.y } ?: 0,
    val maxX: Int = floorTiles.maxOfOrNull { it.x } ?: 0,
    val maxY: Int = floorTiles.maxOfOrNull { it.y } ?: 0,
    val centerX: Float = (minX + maxX + 1) * 0.5f,
    val centerY: Float = (minY + maxY + 1) * 0.5f
) {
    val totalFloorCount: Int get() = floorTiles.size

    fun buildableTiles(): List<GridPos> = floorTiles.filter { pos ->
        pos != bedPos && pos != door.insidePos && buildings.none { it.gridX == pos.x && it.gridY == pos.y }
    }

    fun buildingAt(pos: GridPos): BuildingInstance? =
        buildings.firstOrNull { it.gridX == pos.x && it.gridY == pos.y }

    fun maxConsoleLevel(): Int =
        buildings.filter { it.type == BuildingType.GAME_CONSOLE }.maxOfOrNull { it.level } ?: 0

    fun hasTech(type: BuildingType): Boolean =
        buildings.any { it.type == type }

    fun countType(type: BuildingType): Int =
        buildings.count { it.type == type }
}

data class SurvivorState(
    val id: Int,
    val name: String,
    val isPlayer: Boolean,
    val avatarIndex: Int,
    val colorHex: Long,
    var x: Float,
    var y: Float,
    var targetRoomId: Int? = null,
    var roomId: Int? = null,
    var isSleeping: Boolean = false,
    var isAlive: Boolean = true,
    var coins: Double = 20.0,
    var energy: Double = 0.0,
    var coinRate: Double = 0.0,
    var energyRate: Double = 0.0,
    val path: MutableList<GridPos> = mutableListOf(),
    var repairSkillCooldown: Float = 0f,
    var totalGoldEarned: Double = 0.0,
    var totalDamageDealt: Double = 0.0,
    var aiThinkTimer: Float = 0f,
    val strategyId: String = "classic",
    var vx: Float = 0f,
    var vy: Float = 0f,
    var facingLeft: Boolean = false,
    var walkPhase: Float = 0f,
    var isMoving: Boolean = false,
    var walkBlend: Float = 0f,
    var stepDustAccum: Float = 0f
)

data class GhostStateData(
    val name: String = "猎梦者",
    var x: Float,
    var y: Float,
    var level: Int = 1,
    var maxLevelReached: Int = 1,
    var hp: Float,
    var maxHp: Float,
    var xp: Float = 0f,
    var xpToNext: Float,
    var atk: Float,
    var atkInterval: Float = 1.0f,
    var moveSpeed: Float = 3.4f,
    var state: GhostState = GhostState.WAITING,
    var targetRoomId: Int? = null,
    var lastSiegeRoomId: Int? = null,
    var previousSiegeRoomId: Int? = null,
    var siegeLimitSeconds: Float = Float.POSITIVE_INFINITY,
    val path: MutableList<GridPos> = mutableListOf(),
    var atkTimer: Float = 0f,
    var attackDurationOnCurrentDoor: Float = 0f,
    var rageTimer: Float = 0f,
    var rageCooldown: Float = 0f,
    var shockCooldown: Float = 0f,
    var stunTimer: Float = 0f,
    var rootTimer: Float = 0f,
    var frostSlowTimer: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var animPhase: Float = 0f,
    var totalDoorsBroken: Int = 0,
    var totalKills: Int = 0,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var facingLeft: Boolean = false,
    var attackAnimTimer: Float = 0f,
    var attackAnimDuration: Float = 0.34f,
    var attackTargetX: Float = 0f,
    var attackTargetY: Float = 0f,
    var attackSwingSign: Float = 1f,
    var attackIntensity: Float = 1f
) {
    val hpRatio: Float get() = if (maxHp > 0f) (hp / maxHp).coerceIn(0f, 1f) else 0f
    val xpRatio: Float get() = if (xpToNext > 0f) (xp / xpToNext).coerceIn(0f, 1f) else 0f
    val isRaging: Boolean get() = rageTimer > 0f
    val isAttackAnimating: Boolean get() = attackAnimTimer > 0f && attackAnimDuration > 0f
    val attackAnimProgress: Float
        get() = if (isAttackAnimating) (1f - (attackAnimTimer / attackAnimDuration)).coerceIn(0f, 1f) else 0f
}

data class Projectile(
    val id: Int,
    val fromX: Float,
    val fromY: Float,
    var x: Float,
    var y: Float,
    val speed: Float,
    val damage: Float,
    val colorHex: Long,
    val radius: Float,
    val turretLevel: Int,
    val sourceRoomId: Int,
    val isTalisman: Boolean = false,
    val isNet: Boolean = false,
    val isFrost: Boolean = false
)

data class FloatingText(
    val id: Int,
    var x: Float,
    var y: Float,
    val text: String,
    val colorHex: Long,
    var life: Float,
    val maxLife: Float
)

enum class VisualEffectType {
    HIT_SPARK,
    SHOCK_WAVE,
    SHIELD_BURST,
    TALISMAN_CHARM,
    TRAP_NET,
    REPAIR_BEAM,
    GUILLOTINE_SLASH,
    LEVEL_UP_RING,
    TESLA_ARC,
    MINE_BLAST,
    HOLY_HEAL,
    FOOTSTEP_DUST,
    GHOST_CLAW_SLASH
}

data class VisualEffect(
    val id: Int,
    val type: VisualEffectType,
    val x: Float,
    val y: Float,
    val targetX: Float = x,
    val targetY: Float = y,
    val radius: Float,
    val colorHex: Long,
    var life: Float,
    val maxLife: Float
)

data class GameAlert(
    val id: Int,
    val message: String,
    val isDanger: Boolean,
    var remainingTime: Float
)

data class MetaBonuses(
    val initialGoldBonus: Int = 0,
    val doorHpMultiplier: Float = 1f,
    val turretDamageMultiplier: Float = 1f,
    val energyCostMultiplier: Float = 1f
)

data class MatchConfig(
    val isSpectatorMode: Boolean = false,
    val playerAvatarIndex: Int = 0,
    val survivorStrategyId: String = "classic",
    val ghostStrategyId: String = "classic_ghost",
    val rulesPolicyId: String = "classic_rules",
    val playerRole: PlayerRole = if (isSpectatorMode) PlayerRole.SPECTATOR else PlayerRole.SURVIVOR
) {
    val effectivePlayerRole: PlayerRole get() = if (isSpectatorMode) PlayerRole.SPECTATOR else playerRole
    val isGhostPlayerMode: Boolean get() = effectivePlayerRole == PlayerRole.GHOST
}

data class GameState(
    val mapWidth: Int,
    val mapHeight: Int,
    val tiles: Array<Array<TileType>>,
    val rooms: MutableList<RoomState>,
    val survivors: MutableList<SurvivorState>,
    val ghost: GhostStateData,
    val ghostSpawnPos: GridPos,
    val projectiles: MutableList<Projectile> = mutableListOf(),
    val floatingTexts: MutableList<FloatingText> = mutableListOf(),
    val effects: MutableList<VisualEffect> = mutableListOf(),
    val alerts: MutableList<GameAlert> = mutableListOf(),
    var phase: GamePhase = GamePhase.COUNTDOWN,
    var countdownRemaining: Float = 30f,
    var elapsedSeconds: Float = 0f,
    var survivalLimitSeconds: Float = 360f,
    var speedMultiplier: Int = 1,
    var isPaused: Boolean = false,
    val isSpectatorMode: Boolean = false,
    var victoryReason: String = "",
    var rewardCoinsGranted: Int = 0,
    val survivorStrategyId: String = "classic",
    val ghostStrategyId: String = "classic_ghost",
    val rulesPolicyId: String = "classic_rules",
    var stateVersion: Long = 0L,
    val playerRole: PlayerRole = if (isSpectatorMode) PlayerRole.SPECTATOR else PlayerRole.SURVIVOR
) {
    val isGhostPlayerMode: Boolean get() = playerRole == PlayerRole.GHOST

    val roomByIdMap: Map<Int, RoomState> = rooms.associateBy { it.id }
    val roomGrid: IntArray = IntArray(mapWidth * mapHeight) { -1 }.also { grid ->
        for (room in rooms) {
            for (pos in room.floorTiles) {
                if (pos.x in 0 until mapWidth && pos.y in 0 until mapHeight) {
                    grid[pos.y * mapWidth + pos.x] = room.id
                }
            }
        }
    }

    fun player(): SurvivorState? = survivors.firstOrNull { it.isPlayer }
    fun roomById(id: Int?): RoomState? = if (id == null) null else roomByIdMap[id]
    fun aliveSurvivorsCount(): Int = survivors.count { it.isAlive }

    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}
