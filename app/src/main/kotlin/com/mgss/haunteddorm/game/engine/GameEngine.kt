package com.mgss.haunteddorm.game.engine

import com.mgss.haunteddorm.game.config.DormMapTemplates
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.model.BuildingInstance
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.FloatingText
import com.mgss.haunteddorm.game.model.GameAlert
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GhostStateData
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.PlayerRole
import com.mgss.haunteddorm.game.model.Projectile
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.SurvivorState
import com.mgss.haunteddorm.game.model.TileType
import com.mgss.haunteddorm.game.model.VisualEffect
import com.mgss.haunteddorm.game.model.VisualEffectType
import com.mgss.haunteddorm.game.strategy.GameRulesPolicy
import com.mgss.haunteddorm.game.strategy.GhostStrategy
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.game.strategy.SurvivorAction
import com.mgss.haunteddorm.game.strategy.SurvivorStrategy
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.random.Random

/**
 * 《猛鬼宿舍》核心固定步长模拟引擎（纯 Kotlin，支持真机 60fps 与 JVM 无头单测）。
 */
class GameEngine(
    val config: MatchConfig = MatchConfig(),
    val metaBonuses: MetaBonuses = MetaBonuses(),
    private val soundSink: SoundSink = NoOpSoundSink,
    private val random: Random = Random.Default
) {
    private val bodyRadius = 0.29f
    private val survivorStrategy: SurvivorStrategy = StrategyRegistry.getSurvivorStrategy(config.survivorStrategyId)
    private val ghostStrategy: GhostStrategy = StrategyRegistry.getGhostStrategy(config.ghostStrategyId)
    private val rulesPolicy: GameRulesPolicy = StrategyRegistry.getRulesPolicy(config.rulesPolicyId)

    val state: GameState

    private var nextEntityId = 1
    private var economyTickAccum = 0f
    private var joystickDx = 0f
    private var joystickDy = 0f
    private var ghostManualMovement = false
    private var ghostDepartureRoom: RoomState? = null
    private var ghostStateBeforeStun = GhostState.PATROLLING
    private var pathRepathTimer = 0f
    private var lastCountdownBeepSec = 4

    init {
        val role = config.effectivePlayerRole
        val map = DormMapTemplates.createClassic16RoomMap(if (config.isGhostPlayerMode) MetaBonuses() else metaBonuses)
        val spawnStarts = listOf(
            GridPos(16, 16), GridPos(19, 16), GridPos(15, 25),
            GridPos(20, 25), GridPos(14, 15), GridPos(21, 15)
        )
        val avatarColors = listOf(
            0xFF4ADE80L, 0xFF40C4FFL, 0xFFFFD54FL,
            0xFFFF8A65L, 0xFFCE93D8L, 0xFFF48FB1L
        )
        val aiNames = listOf("学霸小绿", "双马尾小紫", "眼镜侠阿黄", "熬夜哥橙", "电竞妹粉", "卷王阿蓝")

        val survivors = mutableListOf<SurvivorState>()
        for (i in 0 until 6) {
            val isHumanPlayer = role == PlayerRole.SURVIVOR && i == 0
            val avatarIdx = if (isHumanPlayer) config.playerAvatarIndex else (i % 3)
            val startPos = spawnStarts[i]
            val starterCoins = 20.0 + if (isHumanPlayer) metaBonuses.initialGoldBonus else 0
            survivors.add(
                SurvivorState(
                    id = i + 1,
                    name = if (isHumanPlayer) "我(${aiNames[avatarIdx]})" else aiNames[i],
                    isPlayer = isHumanPlayer,
                    avatarIndex = avatarIdx,
                    colorHex = avatarColors[i],
                    x = startPos.x + 0.5f,
                    y = startPos.y + 0.5f,
                    coins = starterCoins,
                    energy = 0.0,
                    aiThinkTimer = i * 0.07f,
                    strategyId = config.survivorStrategyId
                )
            )
        }

        val ghostLv1 = GameBalanceConfig.ghostDef(1)
        val ghost = GhostStateData(
            x = map.ghostSpawnPos.x + 0.5f,
            y = map.ghostSpawnPos.y + 0.5f,
            level = 1,
            maxLevelReached = 1,
            hp = ghostLv1.maxHp,
            maxHp = ghostLv1.maxHp,
            xp = 0f,
            xpToNext = ghostLv1.xpToNext,
            atk = ghostLv1.atk,
            moveSpeed = GameBalanceConfig.GHOST_BASE_MOVE_SPEED,
            state = GhostState.WAITING
        )

        state = GameState(
            mapWidth = map.width,
            mapHeight = map.height,
            tiles = map.tiles,
            rooms = map.rooms,
            survivors = survivors,
            ghost = ghost,
            ghostSpawnPos = map.ghostSpawnPos,
            phase = GamePhase.COUNTDOWN,
            countdownRemaining = GameBalanceConfig.COUNTDOWN_SECONDS,
            survivalLimitSeconds = rulesPolicy.survivalVictorySeconds,
            isSpectatorMode = role == PlayerRole.SPECTATOR,
            playerRole = role,
            survivorStrategyId = config.survivorStrategyId,
            ghostStrategyId = config.ghostStrategyId,
            rulesPolicyId = config.rulesPolicyId
        )

        addAlert(
            when (role) {
                PlayerRole.SPECTATOR -> "AI 观战中"
                PlayerRole.GHOST -> "猛鬼尚未苏醒 · 可拖动地图侦察宿舍"
                PlayerRole.SURVIVOR -> "寻找空宿舍 · 进房上床"
            },
            isDanger = false,
            duration = 3.5f
        )
        val focus = state.player()
        soundSink.updateListener(
            focus?.x ?: (state.mapWidth * 0.5f),
            focus?.y ?: (state.mapHeight * 0.5f)
        )
        soundSink.play(SoundEffect.MATCH_START)
    }

    private fun nextId(): Int = nextEntityId++

    fun setJoystick(dx: Float, dy: Float) {
        if (!dx.isFinite() || !dy.isFinite()) return
        val len = hypot(dx, dy)
        if (state.isGhostPlayerMode && len > 0.05f && !canCommandPlayerGhost()) return
        if (len > 1f) {
            joystickDx = dx / len
            joystickDy = dy / len
        } else {
            joystickDx = dx
            joystickDy = dy
        }
        if (state.isGhostPlayerMode) {
            if (len > 0.05f && state.ghost.rootTimer <= 0f) takeManualGhostControl()
        } else if (len > 0.1f) {
            state.player()?.path?.clear()
        }
    }

    fun commandGhostAttackRoom(roomId: Int): Boolean {
        if (!canCommandPlayerGhost()) return false
        val g = state.ghost
        val room = state.roomById(roomId) ?: return false
        if (!roomHasLivingOwner(room)) {
            val msg = "${room.label} 为空房间，请点击有人宿舍门进攻"
            if (state.alerts.lastOrNull()?.message != msg) {
                addAlert(msg, isDanger = false, duration = 2.0f)
            }
            return false
        }
        val dest = if (room.door.isBroken) room.bedPos else room.door.outsidePos
        val path = playerGhostPathTo(dest) ?: return false
        val start = GridPos(g.x.toInt(), g.y.toInt())
        val nextState = when {
            room.door.isBroken -> GhostState.ENTERING_ROOM
            start == dest -> GhostState.ATTACKING_DOOR
            else -> GhostState.MOVING_TO_DOOR
        }
        if (g.targetRoomId == roomId && g.state == nextState) return true
        val previousRoomId = g.targetRoomId
        if (g.state == GhostState.ATTACKING_DOOR && previousRoomId != roomId) {
            triggerTrapNetIfPresent(previousRoomId)
        }
        setPlayerGhostAction(nextState, roomId, path)
        return true
    }

    fun commandGhostRetreat(): Boolean {
        if (!canCommandPlayerGhost()) return false
        val g = state.ghost
        if (g.state == GhostState.RETREATING || g.state == GhostState.HEALING) {
            g.attackAnimTimer = 0f
            return true
        }
        val path = playerGhostPathTo(state.ghostSpawnPos) ?: return false
        if (g.state == GhostState.ATTACKING_DOOR) triggerTrapNetIfPresent(g.targetRoomId)
        g.lastRetreatedFromRoomId = g.targetRoomId
        setPlayerGhostAction(GhostState.RETREATING, roomId = null, path = path)
        g.attackAnimTimer = 0f
        soundSink.playAt(SoundEffect.GHOST_RETREAT, g.x, g.y)
        if (g.rootTimer <= 0f) addAlert("返回祭坛回血 · 点门或推摇杆可中断", isDanger = false, duration = 2.8f)
        return true
    }

    fun tryUsePlayerGhostSkill(skill: GhostSkillType): Boolean {
        val g = state.ghost
        val ready = when (skill) {
            GhostSkillType.RAGE -> g.level >= GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL && g.rageCooldown <= 0f
            GhostSkillType.SHOCK -> g.level >= GameBalanceConfig.GHOST_SHOCK_UNLOCK_LEVEL && g.shockCooldown <= 0f
        }
        if (!canCommandPlayerGhost() || !ready) {
            soundSink.play(SoundEffect.UI_DENY)
            return false
        }
        val target = state.roomById(g.targetRoomId)?.takeIf {
            g.state == GhostState.ATTACKING_DOOR && roomHasLivingOwner(it)
        }
        val talisman = target?.let(::readyTalisman) ?: state.rooms.asSequence()
            .filter(::roomHasLivingOwner)
            .mapNotNull(::readyTalisman)
            .map { it to hypot(it.gridX + 0.5f - g.x, it.gridY + 0.5f - g.y) }
            .filter { (_, distance) -> distance <= GameBalanceConfig.GHOST_SHOCK_RANGE_TILES }
            .minByOrNull { (_, distance) -> distance }
            ?.first
        return tryTriggerGhostSkill(skill, talisman)
    }

    private fun canCommandPlayerGhost(): Boolean {
        val g = state.ghost
        if (!state.isGhostPlayerMode || state.phase != GamePhase.PLAYING || state.isPaused ||
            g.state == GhostState.DEAD || g.state == GhostState.WAITING
        ) return false
        if (g.stunTimer > 0f || g.state == GhostState.STUNNED) {
            if (state.alerts.lastOrNull()?.message != "被控中") addAlert("被控中", isDanger = true, duration = 1.5f)
            return false
        }
        return true
    }

    private fun roomHasLivingOwner(room: RoomState): Boolean =
        state.survivors.any { it.id == room.ownerSurvivorId && it.isAlive }

    private fun playerGhostPathTo(dest: GridPos): List<GridPos>? {
        val g = state.ghost
        val start = GridPos(g.x.toInt(), g.y.toInt())
        val path = GridPathfinder.findPath(state, start, dest)
        if (!GridPathfinder.isWalkableTile(state, dest, emptySet()) || start != dest && path.isEmpty()) {
            addAlert("目标不可达", isDanger = true, duration = 2f)
            return null
        }
        // 从摇杆停下的位置先回到格子中心，再沿 BFS 跨格，避免斜切门框。
        return if (hypot(start.x + 0.5f - g.x, start.y + 0.5f - g.y) > 0.01f) listOf(start) + path else path
    }

    private fun setPlayerGhostAction(nextState: GhostState, roomId: Int?, path: List<GridPos>) {
        val g = state.ghost
        g.state = nextState
        g.targetRoomId = roomId
        g.attackDurationOnCurrentDoor = 0f
        g.path.clear()
        if (nextState == GhostState.ATTACKING_DOOR) {
            // 保留攻击计时，避免反复点门绕过攻速限制。
            if (g.atkTimer <= 0f) g.atkTimer = 0.1f
        } else {
            g.path.addAll(path)
        }
        g.vx = 0f
        g.vy = 0f
        joystickDx = 0f
        joystickDy = 0f
        ghostManualMovement = false
        ghostDepartureRoom = null
    }

    private fun takeManualGhostControl() {
        if (ghostManualMovement) return
        val g = state.ghost
        ghostDepartureRoom = state.roomById(g.targetRoomId)?.takeIf { g.state == GhostState.ATTACKING_DOOR }
        ghostManualMovement = true
        g.state = GhostState.PATROLLING
        g.targetRoomId = null
        g.attackDurationOnCurrentDoor = 0f
        g.path.clear()
    }

    fun setPlayerWalkTarget(pos: GridPos): Boolean {
        val player = state.player() ?: return false
        if (!player.isAlive || player.isSleeping) return false
        val start = GridPos(player.x.toInt(), player.y.toInt())
        val allowed = state.rooms.filter { it.ownerSurvivorId == null || it.ownerSurvivorId == player.id }
            .map { it.id }.toSet()
        val path = GridPathfinder.findPath(state, start, pos, allowed)
        if (path.isEmpty() && start != pos) return false
        player.path.clear()
        player.path.addAll(path)
        return true
    }

    /**
     * 查找玩家当前脚下（或门洞门槛内）所处的空房间（用于点亮“上床”按钮）。
     */
    fun getPlayerCurrentEmptyRoom(): RoomState? {
        val player = state.player() ?: return null
        if (!player.isAlive || player.isSleeping) return null
        val pos = GridPos(player.x.toInt(), player.y.toInt())
        val insideRoom = GridPathfinder.findRoomAt(state, pos)
        if (insideRoom != null) {
            return if (insideRoom.ownerSurvivorId == null || insideRoom.ownerSurvivorId == player.id) insideRoom else null
        }
        return state.rooms.firstOrNull { r ->
            (r.ownerSurvivorId == null || r.ownerSurvivorId == player.id) &&
                pos == r.door.outsidePos &&
                hypot(player.x - (r.door.insidePos.x + 0.5f), player.y - (r.door.insidePos.y + 0.5f)) <= 0.85f
        }
    }

    fun enterBedInCurrentRoom(): Boolean {
        val player = state.player() ?: return false
        val room = getPlayerCurrentEmptyRoom() ?: return false
        return occupyAndSleep(player, room)
    }

    private fun occupyAndSleep(survivor: SurvivorState, room: RoomState): Boolean {
        if (!survivor.isAlive || survivor.isSleeping) return false
        if (room.ownerSurvivorId != null && room.ownerSurvivorId != survivor.id) return false
        room.ownerSurvivorId = survivor.id
        room.door.isClosed = true
        if (survivor.isPlayer && metaBonuses.doorHpMultiplier != 1f) {
            val baseHp = GameBalanceConfig.doorDef(room.door.level).maxHp
            val scaledMax = baseHp * metaBonuses.doorHpMultiplier
            room.door.maxHp = scaledMax
            room.door.hp = scaledMax
        }
        survivor.roomId = room.id
        survivor.targetRoomId = room.id
        survivor.isSleeping = true
        survivor.vx = 0f
        survivor.vy = 0f
        survivor.isMoving = false
        survivor.walkPhase = 0f
        survivor.walkBlend = 0f
        survivor.stepDustAccum = 0f
        survivor.path.clear()
        survivor.x = room.bedPos.x + 0.5f
        survivor.y = room.bedPos.y + 0.5f
        recomputeSurvivorRates(survivor, room)
        if (survivor.isPlayer) {
            soundSink.play(SoundEffect.BED_SLEEP)
            addAlert("已上床产金 · 点空地建造", isDanger = false, duration = 3.0f)
        }
        checkAllInBedFastForward()
        return true
    }

    private fun checkAllInBedFastForward() {
        if (state.phase != GamePhase.COUNTDOWN) return
        val alive = state.survivors.filter { it.isAlive }
        if (alive.isNotEmpty() && alive.all { it.isSleeping } && state.countdownRemaining > GameBalanceConfig.ALL_IN_BED_FAST_COUNTDOWN) {
            state.countdownRemaining = GameBalanceConfig.ALL_IN_BED_FAST_COUNTDOWN
            addAlert("全员躺平 · 3s 后鬼入场", isDanger = true, duration = 2.6f)
        }
    }

    /**
     * 主模拟步进（钳制单帧 dt，并按倍速分段子步进保证高频倍速确定性）。
     */
    fun step(rawDt: Float) {
        if (state.isPaused) return
        if (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT) return
        val clamped = rawDt.coerceIn(0f, 0.05f)
        if (clamped <= 0f) return

        val totalSimDt = clamped * state.speedMultiplier.coerceIn(1, 3)
        var remaining = totalSimDt
        while (remaining > 0.0001f) {
            val subDt = min(0.05f, remaining)
            stepSingle(subDt)
            remaining -= subDt
            if (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT) break
        }
        state.stateVersion++
    }

    private fun stepSingle(dt: Float) {
        updateEffectsAndAlerts(dt)
        updateCooldowns(dt)

        when (state.phase) {
            GamePhase.COUNTDOWN -> stepCountdown(dt)
            GamePhase.PLAYING -> stepPlaying(dt)
            GamePhase.VICTORY, GamePhase.DEFEAT -> return
        }
    }

    private fun stepCountdown(dt: Float) {
        state.countdownRemaining = max(0f, state.countdownRemaining - dt)
        if (state.countdownRemaining > 0f && state.countdownRemaining <= 3.0f) {
            val sec = kotlin.math.ceil(state.countdownRemaining).toInt().coerceIn(1, 3)
            if (sec < lastCountdownBeepSec) {
                lastCountdownBeepSec = sec
                soundSink.play(SoundEffect.COUNTDOWN_TICK)
            }
        }
        updatePlayerMovement(dt)
        updateAiRoomSelection(dt)
        checkAllInBedFastForward()

        if (state.countdownRemaining <= 0f) {
            state.phase = GamePhase.PLAYING
            state.ghost.state = GhostState.PATROLLING
            soundSink.playAt(SoundEffect.GHOST_ROAR, state.ghost.x, state.ghost.y)
            val message = if (state.isGhostPlayerMode) "午夜降临！点击宿舍门或推摇杆开始狩猎！"
            else "午夜降临！猎梦者猛鬼已从祭坛苏醒！"
            addAlert(message, isDanger = true, duration = 4.5f)
        }
    }

    private fun stepPlaying(dt: Float) {
        if (state.isGhostPlayerMode && state.ghost.hp <= 0f) {
            evaluateVictoryDefeat()
            return
        }
        state.elapsedSeconds += dt
        updatePlayerMovement(dt)
        updateAiRoomSelection(dt)

        // 1. 经济每秒结算（床 + 矿机 + 游戏机 + 倒刺持续反伤）
        economyTickAccum += dt
        while (economyTickAccum >= 1.0f) {
            economyTickAccum -= 1.0f
            tickEconomyOneSecond()
        }

        // 2. 房门持续自动维修（维修台 + 应急维修主动技能）
        updateDoorRepairs(dt)

        // 3. AI 舍友策略决策（每 0.4s）
        for (s in state.survivors) {
            if (!s.isAlive || !s.isSleeping || s.isPlayer) continue
            val room = state.roomById(s.roomId) ?: continue
            s.aiThinkTimer -= dt
            if (s.aiThinkTimer <= 0f) {
                s.aiThinkTimer = 0.4f
                val action = survivorStrategy.decideAction(s, room, state)
                executeAction(s, room, action)
            }
        }

        // 4. 猛鬼移动、攻门与回血
        updateGhost(dt)
        if (state.isGhostPlayerMode && state.aliveSurvivorsCount() == 0) {
            evaluateVictoryDefeat()
            return
        }

        // 5. 全图跨房交叉火力炮台与断头台
        updateTurretsAndTech(dt)

        // 6. 弹道飞行与命中结算
        updateProjectiles(dt)

        // 7. 胜负判定
        evaluateVictoryDefeat()
    }

    private fun updatePlayerMovement(dt: Float) {
        val player = state.player() ?: return
        if (!player.isAlive || player.isSleeping) return

        // 若天黑后玩家已经站在空房内（哪怕原地停住），立即自动上床保命
        if (state.phase == GamePhase.PLAYING) {
            getPlayerCurrentEmptyRoom()?.let {
                occupyAndSleep(player, it)
                return
            }
        }

        val speed = GameBalanceConfig.PLAYER_WALK_SPEED
        val joyLen = hypot(joystickDx, joystickDy)
        val hasInput = joyLen > 0.05f
        val targetVx = if (hasInput) (joystickDx / max(1f, joyLen)) * speed else 0f
        val targetVy = if (hasInput) (joystickDy / max(1f, joyLen)) * speed else 0f

        val rate = if (hasInput) 18f else 24f
        val alpha = (1f - exp(-rate * dt)).coerceIn(0f, 1f)
        player.vx += (targetVx - player.vx) * alpha
        player.vy += (targetVy - player.vy) * alpha
        if (!hasInput && abs(player.vx) < 0.04f) player.vx = 0f
        if (!hasInput && abs(player.vy) < 0.04f) player.vy = 0f

        val curSpeed = hypot(player.vx, player.vy)
        if (curSpeed > 0.04f) {
            val prevX = player.x
            val prevY = player.y
            moveEntityContinuously(player, player.vx * dt, player.vy * dt, allowEmptyRooms = true)
            val actualDx = player.x - prevX
            val actualDy = player.y - prevY
            val movedDist = hypot(actualDx, actualDy)
            updateSurvivorWalkAnim(player, movedDist, actualDx, actualDy, dt)
            if (abs(player.vx) > 0.15f) {
                player.facingLeft = player.vx < 0f
            }
            // 若在 PLAYING 阶段自行走入空房则自动上床保命
            if (state.phase == GamePhase.PLAYING) {
                getPlayerCurrentEmptyRoom()?.let { occupyAndSleep(player, it) }
            }
            return
        }

        if (player.path.isNotEmpty()) {
            val allowed = state.rooms.filter { it.ownerSurvivorId == null || it.ownerSurvivorId == player.id }
                .map { it.id }.toSet()
            followPath(player, speed, dt, allowed)
            if (player.path.isEmpty() && state.phase == GamePhase.PLAYING) {
                getPlayerCurrentEmptyRoom()?.let { occupyAndSleep(player, it) }
            }
            return
        }

        updateSurvivorWalkAnim(player, 0f, 0f, 0f, dt)
    }

    private fun moveEntityContinuously(
        survivor: SurvivorState,
        dx: Float,
        dy: Float,
        allowEmptyRooms: Boolean
    ) {
        val allowed = if (allowEmptyRooms) {
            state.rooms.filter { it.ownerSurvivorId == null || it.ownerSurvivorId == survivor.id }.map { it.id }.toSet()
        } else {
            emptySet()
        }

        if (dx != 0f) {
            val candX = (survivor.x + dx).coerceIn(1f + bodyRadius, state.mapWidth - 1f - bodyRadius)
            if (GridPathfinder.isPositionWalkable(state, candX, survivor.y, bodyRadius, allowed)) {
                survivor.x = candX
            } else {
                survivor.x = approachWalkableAxis(survivor.x, candX) {
                    GridPathfinder.isPositionWalkable(state, it, survivor.y, bodyRadius, allowed)
                }
                survivor.vx = 0f

                // 门框斜角顺滑引导（横向撞门框时轻推对齐门洞中心）
                val signDx = if (dx > 0f) 1 else -1
                val cur = GridPos(survivor.x.toInt(), survivor.y.toInt())
                val doorRow = findDoorOffsetForBlockedAxis(cur, signDx, 0, allowed)
                if (doorRow != null && abs(dy) < abs(dx) * 0.35f) {
                    val targetY = cur.y + doorRow + 0.5f
                    val step = (targetY - survivor.y).let { delta ->
                        val maxNudge = abs(dx) * 0.9f
                        if (abs(delta) <= maxNudge) delta else sign(delta) * maxNudge
                    }
                    val nudgedY = survivor.y + step
                    if (GridPathfinder.isPositionWalkable(state, survivor.x, nudgedY, bodyRadius, allowed)) {
                        survivor.y = nudgedY
                    }
                }
            }
        }

        if (dy != 0f) {
            val candY = (survivor.y + dy).coerceIn(1f + bodyRadius, state.mapHeight - 1f - bodyRadius)
            if (GridPathfinder.isPositionWalkable(state, survivor.x, candY, bodyRadius, allowed)) {
                survivor.y = candY
            } else {
                survivor.y = approachWalkableAxis(survivor.y, candY) {
                    GridPathfinder.isPositionWalkable(state, survivor.x, it, bodyRadius, allowed)
                }
                survivor.vy = 0f

                // 门框斜角顺滑引导（纵向撞门框时轻推对齐门洞中心）
                val signDy = if (dy > 0f) 1 else -1
                val cur = GridPos(survivor.x.toInt(), survivor.y.toInt())
                val doorCol = findDoorOffsetForBlockedAxis(cur, 0, signDy, allowed)
                if (doorCol != null && abs(dx) < abs(dy) * 0.35f) {
                    val targetX = cur.x + doorCol + 0.5f
                    val step = (targetX - survivor.x).let { delta ->
                        val maxNudge = abs(dy) * 0.9f
                        if (abs(delta) <= maxNudge) delta else sign(delta) * maxNudge
                    }
                    val nudgedX = survivor.x + step
                    if (GridPathfinder.isPositionWalkable(state, nudgedX, survivor.y, bodyRadius, allowed)) {
                        survivor.x = nudgedX
                    }
                }
            }
        }
    }

    /**
     * 检查当前格或紧邻 1 格内是否存在对应方向可通行门洞，返回相对主轴偏移 (-1/0/+1) 以引导角色平滑进门。
     */
    private fun findDoorOffsetForBlockedAxis(
        cur: GridPos,
        stepX: Int,
        stepY: Int,
        allowed: Set<Int>
    ): Int? {
        for (offset in listOf(0, -1, 1)) {
            val checkFrom = if (stepX != 0) GridPos(cur.x, cur.y + offset) else GridPos(cur.x + offset, cur.y)
            val checkTo = GridPos(checkFrom.x + stepX, checkFrom.y + stepY)
            if (GridPathfinder.canStep(state, checkFrom, checkTo, allowed)) {
                return offset
            }
        }
        return null
    }

    private fun updateAiRoomSelection(dt: Float) {
        pathRepathTimer -= dt
        val shouldRepath = pathRepathTimer <= 0f
        if (shouldRepath) pathRepathTimer = 0.5f

        for (s in state.survivors) {
            if (!s.isAlive || s.isSleeping || s.isPlayer) continue
            var targetRoom = state.roomById(s.targetRoomId)
            if (targetRoom == null || (targetRoom.ownerSurvivorId != null && targetRoom.ownerSurvivorId != s.id)) {
                val chosenId = survivorStrategy.chooseRoom(s, state)
                s.targetRoomId = chosenId
                targetRoom = state.roomById(chosenId)
                s.path.clear()
            }
            val room = targetRoom ?: continue

            if (s.path.isEmpty() || shouldRepath && s.path.isEmpty()) {
                val start = GridPos(s.x.toInt(), s.y.toInt())
                val allowed = state.rooms.filter { it.ownerSurvivorId == null || it.ownerSurvivorId == s.id }.map { it.id }.toSet()
                val path = GridPathfinder.findPath(state, start, room.bedPos, allowed)
                if (path.isNotEmpty()) {
                    s.path.clear()
                    s.path.addAll(path)
                } else if (start == room.bedPos) {
                    occupyAndSleep(s, room)
                    continue
                }
            }

            val allowed = state.rooms.filter { it.ownerSurvivorId == null || it.ownerSurvivorId == s.id }.map { it.id }.toSet()
            followPath(s, GameBalanceConfig.AI_WALK_SPEED, dt, allowed)
            val nowTile = GridPos(s.x.toInt(), s.y.toInt())
            if (nowTile == room.bedPos || (s.path.isEmpty() && nowTile in room.floorTiles)) {
                if (room.ownerSurvivorId == null) {
                    occupyAndSleep(s, room)
                } else {
                    s.targetRoomId = null
                    s.path.clear()
                }
            }
        }
    }

    private fun followPath(
        survivor: SurvivorState,
        speed: Float,
        dt: Float,
        allowedRooms: Set<Int>
    ) {
        val prevX = survivor.x
        val prevY = survivor.y
        var budget = speed * dt
        while (budget > 0f && survivor.path.isNotEmpty()) {
            val next = survivor.path.first()
            val curTile = GridPos(survivor.x.toInt(), survivor.y.toInt())
            if (next != curTile && !GridPathfinder.canStep(state, curTile, next, allowedRooms)) {
                survivor.path.clear()
                break
            }
            val tx = next.x + 0.5f
            val ty = next.y + 0.5f
            val dx = tx - survivor.x
            val dy = ty - survivor.y
            val dist = hypot(dx, dy)
            if (abs(dx) > 0.01f) {
                survivor.facingLeft = dx < 0f
            }
            if (dist <= budget) {
                survivor.x = tx
                survivor.y = ty
                survivor.path.removeAt(0)
                budget -= dist
            } else {
                survivor.x += (dx / dist) * budget
                survivor.y += (dy / dist) * budget
                budget = 0f
            }
        }
        val actualDx = survivor.x - prevX
        val actualDy = survivor.y - prevY
        updateSurvivorWalkAnim(survivor, hypot(actualDx, actualDy), actualDx, actualDy, dt)
    }

    private fun updateSurvivorWalkAnim(
        survivor: SurvivorState,
        movedDist: Float,
        dirX: Float,
        dirY: Float,
        dt: Float
    ) {
        val actuallyMoving = movedDist > 0.002f
        survivor.isMoving = actuallyMoving
        val targetBlend = if (actuallyMoving) 1f else 0f
        val alpha = (1f - exp(-14f * dt)).coerceIn(0f, 1f)
        survivor.walkBlend += (targetBlend - survivor.walkBlend) * alpha
        if (!actuallyMoving && survivor.walkBlend < 0.01f) {
            survivor.walkBlend = 0f
        }
        if (actuallyMoving) {
            survivor.walkPhase += movedDist * 2.55f
            survivor.stepDustAccum += movedDist
            if (survivor.stepDustAccum >= 0.85f) {
                survivor.stepDustAccum -= 0.85f
                soundSink.playAt(
                    SoundEffect.FOOTSTEP,
                    survivor.x,
                    survivor.y,
                    intensity = if (survivor.isPlayer) 1.0f else 0.52f
                )
                if (state.effects.size < 48) {
                    val nx = dirX / movedDist
                    val ny = dirY / movedDist
                    state.effects.add(
                        VisualEffect(
                            id = nextId(),
                            type = VisualEffectType.FOOTSTEP_DUST,
                            x = survivor.x - nx * 0.12f,
                            y = survivor.y + 0.24f - ny * 0.06f,
                            radius = 0.16f,
                            colorHex = 0xFFCBD5E1L,
                            life = 0.26f,
                            maxLife = 0.26f
                        )
                    )
                }
            }
        }
    }

    private fun tickEconomyOneSecond() {
        for (room in state.rooms) {
            val ownerId = room.ownerSurvivorId ?: continue
            val owner = state.survivors.firstOrNull { it.id == ownerId } ?: continue
            if (!owner.isAlive || !owner.isSleeping) continue

            val bedIncome = rulesPolicy.computeBedIncome(room, state)
            var mineIncome = 0
            var energyIncome = 0
            for (b in room.buildings) {
                when (b.type) {
                    BuildingType.COPPER_MINE -> mineIncome += GameBalanceConfig.mineDef(b.level).coinPerSec
                    BuildingType.GAME_CONSOLE -> energyIncome += GameBalanceConfig.consoleDef(b.level).energyPerSec
                    else -> Unit
                }
            }
            val baseGold = bedIncome + mineIncome
            val totalGold = if (baseGold > 0 && room.hasTech(BuildingType.GOLD_MAGNET)) {
                max(baseGold + 1, kotlin.math.ceil(baseGold * 1.35).toInt())
            } else {
                baseGold
            }
            owner.coins += totalGold
            owner.energy += energyIncome
            owner.totalGoldEarned += totalGold
            owner.coinRate = totalGold.toDouble()
            owner.energyRate = energyIncome.toDouble()

            if (owner.isPlayer) {
                spawnFloatingText(
                    room.bedPos.x + 0.5f,
                    room.bedPos.y + 0.1f,
                    "+$totalGold 金",
                    0xFFFFD54FL
                )
                if (energyIncome > 0) {
                    spawnFloatingText(
                        room.bedPos.x + 0.5f,
                        room.bedPos.y + 0.65f,
                        "+$energyIncome 电",
                        0xFF40C4FFL
                    )
                }
            }
        }

        // 猛鬼在巡逻/追门/攻门/撤退时每秒获得少量保底成长经验，防止被低级炮台风筝后卡死
        val g = state.ghost
        val activeHunt = g.state == GhostState.PATROLLING ||
            g.state == GhostState.MOVING_TO_DOOR ||
            g.state == GhostState.ATTACKING_DOOR ||
            g.state == GhostState.RETREATING
        if (activeHunt && g.level < 12) {
            val basePassive = GameBalanceConfig.ghostDef(g.level).xpToNext * GameBalanceConfig.GHOST_PASSIVE_XP_RATIO_PER_SEC
            grantGhostXp(rulesPolicy.computeGhostXpGain(basePassive, state))
        }
    }

    private fun updateDoorRepairs(dt: Float) {
        for (room in state.rooms) {
            val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            if (owner == null || !owner.isAlive || room.door.isBroken) continue

            var totalHealPerSec = 0f
            if (room.emergencyRepairRemaining > 0f) {
                room.emergencyRepairRemaining = max(0f, room.emergencyRepairRemaining - dt)
                totalHealPerSec += room.door.maxHp *
                    (GameBalanceConfig.EMERGENCY_REPAIR_TOTAL_HEAL_RATIO / GameBalanceConfig.EMERGENCY_REPAIR_DURATION)
            }
            for (b in room.buildings) {
                if (b.type == BuildingType.REPAIR_STATION) {
                    totalHealPerSec += room.door.maxHp * GameBalanceConfig.repairDef(b.level).healPercentPerSec
                }
            }

            if (totalHealPerSec > 0f && room.door.hp < room.door.maxHp) {
                room.door.hp = min(room.door.maxHp, room.door.hp + totalHealPerSec * dt)
                if (random.nextFloat() < dt * 2.5f) {
                    val repairStation = room.buildings.firstOrNull { it.type == BuildingType.REPAIR_STATION }
                    val sx = (repairStation?.gridX ?: room.bedPos.x) + 0.5f
                    val sy = (repairStation?.gridY ?: room.bedPos.y) + 0.5f
                    state.effects.add(
                        VisualEffect(
                            id = nextId(),
                            type = VisualEffectType.REPAIR_BEAM,
                            x = sx,
                            y = sy,
                            targetX = room.door.insidePos.x + 0.5f,
                            targetY = room.door.insidePos.y + 0.5f,
                            radius = 0.2f,
                            colorHex = 0xFF4ADE80L,
                            life = 0.25f,
                            maxLife = 0.25f
                        )
                    )
                }
            }
        }
    }

    private fun updateGhost(dt: Float) {
        val g = state.ghost
        if (g.attackAnimTimer > 0f) g.attackAnimTimer = max(0f, g.attackAnimTimer - dt)
        if (g.stunTimer > 0f || g.state == GhostState.STUNNED || g.state == GhostState.RETREATING ||
            g.state == GhostState.HEALING || g.state == GhostState.DEAD
        ) {
            g.attackAnimTimer = 0f
        }
        if (g.state == GhostState.DEAD || g.state == GhostState.WAITING) return

        g.animPhase += dt * 4f
        if (g.rageTimer > 0f) g.rageTimer = max(0f, g.rageTimer - dt)
        if (g.rageCooldown > 0f) g.rageCooldown = max(0f, g.rageCooldown - dt)
        if (g.shockCooldown > 0f) g.shockCooldown = max(0f, g.shockCooldown - dt)
        if (g.frostSlowTimer > 0f) g.frostSlowTimer = max(0f, g.frostSlowTimer - dt)
        if (g.hitFlashTimer > 0f) g.hitFlashTimer = max(0f, g.hitFlashTimer - dt)
        val frostMoveMult = if (g.frostSlowTimer > 0f) 0.70f else 1f
        val frostAtkMult = if (g.frostSlowTimer > 0f) 1.30f else 1f

        val playerControlled = state.isGhostPlayerMode
        // 眩晕或定身状态
        if (g.stunTimer > 0f) {
            g.stunTimer = max(0f, g.stunTimer - dt)
            g.state = GhostState.STUNNED
            if (playerControlled && g.stunTimer <= 0f) g.state = ghostStateBeforeStun
            return
        }
        if (g.rootTimer > 0f) {
            g.rootTimer = max(0f, g.rootTimer - dt)
            // 被诱捕器定身时不能移动，但仍会受到炮台集火
            if (g.rootTimer > 0f) return
        }

        val rageMoveMult = if (g.isRaging) GameBalanceConfig.GHOST_RAGE_SPEED_MULT else 1f
        if (playerControlled && updatePlayerGhostMovement(dt, g.moveSpeed * frostMoveMult * rageMoveMult)) return

        // 若场上存在未上床的人类且不在房间内，直接追击走廊玩家
        val exposedPlayer = if (playerControlled) null else state.survivors.firstOrNull {
            it.isAlive && !it.isSleeping && (it.isPlayer || state.phase == GamePhase.PLAYING && it.roomId == null)
        }
        if (exposedPlayer != null && g.state != GhostState.RETREATING && g.state != GhostState.HEALING) {
            g.state = GhostState.CHASING_OUTSIDE
            val targetPos = GridPos(exposedPlayer.x.toInt(), exposedPlayer.y.toInt())
            val curPos = GridPos(g.x.toInt(), g.y.toInt())
            if (g.path.isEmpty() || g.path.lastOrNull() != targetPos) {
                g.path.clear()
                val allowed = state.rooms.filter { it.ownerSurvivorId == null || it.door.isBroken }.map { it.id }.toSet()
                g.path.addAll(GridPathfinder.findPath(state, curPos, targetPos, allowed))
            }
            moveGhostAlongPath(dt, g.moveSpeed * frostMoveMult * rageMoveMult)
            if (hypot(exposedPlayer.x - g.x, exposedPlayer.y - g.y) < 0.72f) {
                eliminateSurvivor(exposedPlayer, room = null)
            }
            return
        }

        // 残血撤退判断
        if (!playerControlled && g.state != GhostState.RETREATING && g.state != GhostState.HEALING &&
            ghostStrategy.shouldRetreat(g, state)
        ) {
            triggerTrapNetIfPresent(g.targetRoomId)
            g.lastRetreatedFromRoomId = g.targetRoomId
            g.targetRoomId = null
            g.attackDurationOnCurrentDoor = 0f
            g.path.clear()
            g.state = GhostState.RETREATING
            g.attackAnimTimer = 0f
            soundSink.playAt(SoundEffect.GHOST_RETREAT, g.x, g.y)
            addAlert("猛鬼残血撤退回祭坛回血！", isDanger = false, duration = 2.8f)
        }

        when (g.state) {
            GhostState.RETREATING -> {
                val cur = GridPos(g.x.toInt(), g.y.toInt())
                val arrivalRadius = if (playerControlled) 0.45f else 0.65f
                if (g.path.isEmpty()) {
                    if (cur != state.ghostSpawnPos) {
                        g.path.addAll(GridPathfinder.findPath(state, cur, state.ghostSpawnPos))
                    } else if (hypot(state.ghostSpawnPos.x + 0.5f - g.x, state.ghostSpawnPos.y + 0.5f - g.y) >= arrivalRadius) {
                        g.path.add(state.ghostSpawnPos)
                    }
                }
                val speed = g.moveSpeed * GameBalanceConfig.GHOST_RETREAT_SPEED_MULT * frostMoveMult
                moveGhostAlongPath(dt, speed * if (playerControlled) rageMoveMult else 1f)
                if (hypot(state.ghostSpawnPos.x + 0.5f - g.x, state.ghostSpawnPos.y + 0.5f - g.y) < arrivalRadius) {
                    g.state = GhostState.HEALING
                    g.path.clear()
                }
            }

            GhostState.HEALING -> {
                g.hp = min(g.maxHp, g.hp + g.maxHp * GameBalanceConfig.GHOST_RETREAT_HEAL_PER_SEC_RATIO * dt)
                val healed = if (playerControlled) g.hp >= g.maxHp else ghostStrategy.shouldResumeHunt(g, state)
                if (healed) {
                    g.state = GhostState.PATROLLING
                    g.targetRoomId = null
                    if (playerControlled) addAlert("生命已回满 · 点击宿舍门继续狩猎", isDanger = false, duration = 3f)
                }
            }

            GhostState.PATROLLING, GhostState.STUNNED -> {
                if (playerControlled) return
                val chosen = ghostStrategy.chooseTargetRoom(g, state)
                if (chosen != null) {
                    g.targetRoomId = chosen
                    g.path.clear()
                    g.attackDurationOnCurrentDoor = 0f
                    g.state = GhostState.MOVING_TO_DOOR
                }
            }

            GhostState.MOVING_TO_DOOR -> {
                val room = state.roomById(g.targetRoomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room == null || owner == null || !owner.isAlive) {
                    g.state = GhostState.PATROLLING
                    g.targetRoomId = null
                    return
                }
                if (room.door.isBroken) {
                    g.state = GhostState.ENTERING_ROOM
                    g.path.clear()
                    return
                }
                val dest = room.door.outsidePos
                val cur = GridPos(g.x.toInt(), g.y.toInt())
                if (g.path.isEmpty()) {
                    if (cur != dest) {
                        g.path.addAll(GridPathfinder.findPath(state, cur, dest))
                    } else if (hypot(dest.x + 0.5f - g.x, dest.y + 0.5f - g.y) >= 0.45f) {
                        g.path.add(dest)
                    }
                }
                val speed = g.moveSpeed * frostMoveMult * rageMoveMult
                moveGhostAlongPath(dt, speed)
                if (hypot(dest.x + 0.5f - g.x, dest.y + 0.5f - g.y) < 0.45f) {
                    g.x = dest.x + 0.5f
                    g.y = dest.y + 0.5f
                    g.path.clear()
                    g.state = GhostState.ATTACKING_DOOR
                    if (!playerControlled || g.atkTimer <= 0f) g.atkTimer = 0.1f
                    g.attackDurationOnCurrentDoor = 0f
                    if (owner.isPlayer) {
                        soundSink.play(SoundEffect.ALARM)
                        addAlert("警报：Lv.${g.level} 猛鬼正在进攻你的宿舍门！", isDanger = true, duration = 3.5f)
                    }
                }
            }

            GhostState.ATTACKING_DOOR -> {
                val room = state.roomById(g.targetRoomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room == null || owner == null || !owner.isAlive) {
                    g.state = GhostState.PATROLLING
                    g.targetRoomId = null
                    return
                }
                if (room.door.isBroken) {
                    g.state = GhostState.ENTERING_ROOM
                    g.path.clear()
                    return
                }

                room.door.underAttackTimer = 1.2f
                g.attackDurationOnCurrentDoor += dt

                // 主动技能释放（狂暴 / 震撼）+ 符咒弹射器反制
                val skill = if (playerControlled) null else ghostStrategy.decideSkill(g, room, state)
                if (skill != null) {
                    tryTriggerGhostSkill(skill, readyTalisman(room))
                    if (g.stunTimer > 0f) return
                }

                // 倒刺持续反伤（每秒 1% 鬼最大生命值）
                if (room.hasTech(BuildingType.THORNS)) {
                    damageGhost(g.maxHp * 0.01f * dt, sourceRoom = room, owner = owner, showPopup = false)
                    if (g.hp <= 0f) return
                }

                // 冰箱减速（攻门间隔 * 1.333）
                val fridgeFactor = if (room.hasTech(BuildingType.FRIDGE)) 1.333f else 1.0f
                val rageSpeedFactor = if (g.isRaging) 0.65f else 1.0f
                val effectiveInterval = g.atkInterval * fridgeFactor * frostAtkMult * rageSpeedFactor

                g.atkTimer -= dt
                if (g.atkTimer <= 0f) {
                    g.atkTimer = effectiveInterval
                    performGhostDoorAttack(room, owner, effectiveInterval)
                }
            }

            GhostState.ENTERING_ROOM -> {
                val room = state.roomById(g.targetRoomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room == null || owner == null || !owner.isAlive) {
                    g.state = GhostState.PATROLLING
                    g.targetRoomId = null
                    return
                }
                val cur = GridPos(g.x.toInt(), g.y.toInt())
                val arrivalRadius = if (playerControlled) 0.45f else 0.65f
                if (g.path.isEmpty()) {
                    if (cur != room.bedPos) {
                        g.path.addAll(GridPathfinder.findPath(state, cur, room.bedPos, setOf(room.id)))
                    } else if (hypot(room.bedPos.x + 0.5f - g.x, room.bedPos.y + 0.5f - g.y) >= arrivalRadius) {
                        g.path.add(room.bedPos)
                    }
                }
                val speed = g.moveSpeed * 1.15f * frostMoveMult
                moveGhostAlongPath(dt, speed * if (playerControlled) rageMoveMult else 1f)
                if (hypot(room.bedPos.x + 0.5f - g.x, room.bedPos.y + 0.5f - g.y) < arrivalRadius) {
                    eliminateSurvivor(owner, room)
                    g.targetRoomId = null
                    g.state = GhostState.PATROLLING
                    g.path.clear()
                }
            }

            GhostState.CHASING_OUTSIDE -> {
                // 若此前追击的走廊人类已进房上床，立即恢复巡逻并挑选宿舍门进攻
                g.state = GhostState.PATROLLING
                g.targetRoomId = null
                g.path.clear()
            }

            GhostState.DEAD, GhostState.WAITING -> Unit
        }
    }

    private fun updatePlayerGhostMovement(dt: Float, speed: Float): Boolean {
        val g = state.ghost
        val hasInput = hypot(joystickDx, joystickDy) > 0.05f
        if (!hasInput) {
            if (!ghostManualMovement) return false
            ghostManualMovement = false
            ghostDepartureRoom = null
            g.vx = 0f
            g.vy = 0f
            val room = findSnapRoomOnJoystickRelease()
            if (room != null) {
                val doorDist = hypot(room.door.outsidePos.x + 0.5f - g.x, room.door.outsidePos.y + 0.5f - g.y)
                if (!room.door.isBroken && doorDist < 0.75f) {
                    if (g.state == GhostState.ATTACKING_DOOR && g.targetRoomId == room.id) {
                        g.path.clear()
                    } else {
                        setPlayerGhostAction(GhostState.ATTACKING_DOOR, room.id, emptyList())
                    }
                } else {
                    commandGhostAttackRoom(room.id)
                }
            }
            return false
        }

        takeManualGhostControl()
        val alpha = 1f - exp(-18f * dt)
        g.vx += (joystickDx * speed - g.vx) * alpha
        g.vy += (joystickDy * speed - g.vy) * alpha
        if (abs(g.vx) > 0.15f) g.facingLeft = g.vx < 0f

        val targetX = g.x + g.vx * dt
        val targetY = g.y + g.vy * dt
        val nextX = approachWalkableAxis(g.x, targetX) { isGhostPositionWalkable(it, g.y) }
        val nextY = approachWalkableAxis(g.y, targetY) { isGhostPositionWalkable(nextX, it) }
        val departureRoom = ghostDepartureRoom
        if (departureRoom != null) {
            val doorX = departureRoom.door.insidePos.x + 0.5f
            val doorY = departureRoom.door.insidePos.y + 0.5f
            if (hypot(nextX - doorX, nextY - doorY) > hypot(g.x - doorX, g.y - doorY)) {
                ghostDepartureRoom = null
                triggerTrapNetIfPresent(departureRoom.id)
                if (g.rootTimer > 0f) {
                    g.vx = 0f
                    g.vy = 0f
                    return true
                }
            }
        }
        val blocked = (nextX != targetX) || (nextY != targetY)
        if (nextX != targetX) g.vx = 0f
        if (nextY != targetY) g.vy = 0f
        g.x = nextX
        g.y = nextY
        for (survivor in state.survivors) {
            if (!survivor.isAlive || hypot(survivor.x - g.x, survivor.y - g.y) >= 0.72f) continue
            val tile = GridPos(survivor.x.toInt(), survivor.y.toInt())
            val room = GridPathfinder.findRoomAt(state, tile)
            if (!survivor.isSleeping && room == null) {
                eliminateSurvivor(survivor, room = null)
            } else if (survivor.isSleeping && room != null && room.door.isBroken && survivor.roomId == room.id) {
                eliminateSurvivor(survivor, room = room)
            }
        }
        val pushRoom = if (blocked) findPushAttackDoorRoom(joystickDx, joystickDy) else null
        if (pushRoom != null) {
            if (g.state != GhostState.ATTACKING_DOOR || g.targetRoomId != pushRoom.id) {
                g.state = GhostState.ATTACKING_DOOR
                g.targetRoomId = pushRoom.id
                g.attackDurationOnCurrentDoor = 0f
                g.path.clear()
                if (g.atkTimer <= 0f) g.atkTimer = 0.1f
            }
            ghostDepartureRoom = pushRoom
            return false
        }
        if (g.state != GhostState.PATROLLING) {
            g.state = GhostState.PATROLLING
            g.targetRoomId = null
            g.attackDurationOnCurrentDoor = 0f
            g.path.clear()
        }
        return true
    }

    private fun findPushAttackDoorRoom(dx: Float, dy: Float): RoomState? {
        val g = state.ghost
        val joyLen = hypot(dx, dy)
        if (joyLen <= 0.05f) return null
        return state.rooms.asSequence()
            .filter { !it.door.isBroken && roomHasLivingOwner(it) }
            .mapNotNull { room ->
                val doorDist = hypot(room.door.outsidePos.x + 0.5f - g.x, room.door.outsidePos.y + 0.5f - g.y)
                if (doorDist >= 0.95f) return@mapNotNull null
                val toDoorX = room.door.insidePos.x + 0.5f - g.x
                val toDoorY = room.door.insidePos.y + 0.5f - g.y
                val toDoorLen = hypot(toDoorX, toDoorY)
                if (toDoorLen <= 0.001f) return@mapNotNull null
                val alignment = (dx * toDoorX + dy * toDoorY) / (joyLen * toDoorLen)
                if (alignment > 0.35f) room to doorDist else null
            }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    private fun findSnapRoomOnJoystickRelease(): RoomState? {
        val g = state.ghost
        val start = GridPos(g.x.toInt(), g.y.toInt())
        GridPathfinder.findRoomAt(state, start)
            ?.takeIf { it.door.isBroken && roomHasLivingOwner(it) }
            ?.let { return it }
        return state.rooms.asSequence()
            .filter { roomHasLivingOwner(it) }
            .map { it to hypot(it.door.outsidePos.x + 0.5f - g.x, it.door.outsidePos.y + 0.5f - g.y) }
            .filter { (_, distance) -> distance < 1.50f }
            .sortedBy { (_, distance) -> distance }
            .firstOrNull { (room, _) ->
                start == room.door.outsidePos ||
                    GridPathfinder.findPath(state, start, room.door.outsidePos).let { it.isNotEmpty() && it.size <= 2 }
            }
            ?.first
    }

    private fun isGhostPositionWalkable(x: Float, y: Float): Boolean =
        GridPathfinder.isPositionWalkable(state, x, y, bodyRadius, emptySet())

    // 贴墙二分逼近，兼顾连续移动与门框碰撞。
    private inline fun approachWalkableAxis(from: Float, to: Float, walkable: (Float) -> Boolean): Float {
        if (walkable(to)) return to
        var near = from
        var far = to
        repeat(4) {
            val mid = (near + far) * 0.5f
            if (walkable(mid)) near = mid else far = mid
        }
        return near
    }

    private fun triggerGhostAttackAnimation(
        targetX: Float,
        targetY: Float,
        baseDuration: Float,
        intensity: Float,
        maxDurationCap: Float = Float.MAX_VALUE
    ) {
        val g = state.ghost
        g.attackTargetX = targetX
        g.attackTargetY = targetY
        if (abs(targetX - g.x) > 0.05f) g.facingLeft = targetX < g.x
        g.attackSwingSign = if (g.attackSwingSign >= 0f) -1f else 1f
        val duration = min(baseDuration, maxDurationCap).coerceAtLeast(0.16f)
        g.attackAnimDuration = duration
        g.attackAnimTimer = duration
        g.attackIntensity = intensity
    }

    private fun performGhostDoorAttack(
        room: RoomState,
        owner: SurvivorState,
        effectiveIntervalSec: Float = state.ghost.atkInterval
    ) {
        val g = state.ghost
        val door = room.door
        val doorMidX = (door.insidePos.x + door.outsidePos.x) * 0.5f + 0.5f
        val doorMidY = (door.insidePos.y + door.outsidePos.y) * 0.5f + 0.5f
        val raging = g.isRaging
        triggerGhostAttackAnimation(
            doorMidX,
            doorMidY,
            if (raging) GhostAttackAnimator.RAGE_DURATION_SEC else GhostAttackAnimator.NORMAL_DURATION_SEC,
            if (raging) 1.35f else 1f,
            maxDurationCap = effectiveIntervalSec * 0.92f
        )
        soundSink.playAt(SoundEffect.DOOR_SCRATCH, door.outsidePos.x + 0.5f, door.outsidePos.y + 0.5f)
        soundSink.playAt(SoundEffect.GHOST_ATTACK, g.x, g.y, intensity = if (raging) 1f else 0.92f)

        door.hitFlashTimer = 0.18f
        door.shakeTimer = 0.22f

        // 圣水瓶：门血量 < 75% 且未进入冷却时回 25% 血并减速猛鬼 1.5s
        if (door.hpRatio < 0.75f && room.hasTech(BuildingType.HOLY_WATER)) {
            val holy = room.buildings.firstOrNull { it.type == BuildingType.HOLY_WATER }
            if (holy != null && holy.cooldownTimer <= 0f) {
                holy.cooldownTimer = GameBalanceConfig.TECH_DEFS[BuildingType.HOLY_WATER]!!.cooldownSec
                door.hp = min(door.maxHp, door.hp + door.maxHp * 0.25f)
                g.frostSlowTimer = max(g.frostSlowTimer, 1.5f)
                state.effects.add(
                    VisualEffect(
                        id = nextId(),
                        type = VisualEffectType.HOLY_HEAL,
                        x = door.insidePos.x + 0.5f,
                        y = door.insidePos.y + 0.5f,
                        radius = 1.1f,
                        colorHex = 0xFF38BDF8L,
                        life = 0.55f,
                        maxLife = 0.55f
                    )
                )
                spawnFloatingText(door.insidePos.x + 0.5f, door.insidePos.y + 0.1f, "+25% 圣水", 0xFF38BDF8L)
                soundSink.playAt(
                    SoundEffect.HOLY_HEAL,
                    door.insidePos.x + 0.5f,
                    door.insidePos.y + 0.5f,
                    intensity = if (owner.isPlayer) 1.0f else 0.72f
                )
            }
        }

        // 能量罩：血量 < 30% 且未进入冷却时自动激活 3 秒无敌护盾
        if (door.shieldTimer <= 0f && door.hpRatio < 0.30f && room.hasTech(BuildingType.ENERGY_SHIELD)) {
            val shieldBuilding = room.buildings.firstOrNull { it.type == BuildingType.ENERGY_SHIELD }
            if (shieldBuilding != null && shieldBuilding.cooldownTimer <= 0f) {
                val def = GameBalanceConfig.TECH_DEFS[BuildingType.ENERGY_SHIELD]!!
                shieldBuilding.cooldownTimer = def.cooldownSec
                door.shieldTimer = 3.0f
                state.effects.add(
                    VisualEffect(
                        id = nextId(),
                        type = VisualEffectType.SHIELD_BURST,
                        x = door.insidePos.x + 0.5f,
                        y = door.insidePos.y + 0.5f,
                        radius = 1.2f,
                        colorHex = 0xFF22D3EEL,
                        life = 0.6f,
                        maxLife = 0.6f
                    )
                )
                soundSink.playAt(
                    SoundEffect.SHIELD_ACTIVATE,
                    door.insidePos.x + 0.5f,
                    door.insidePos.y + 0.5f,
                    intensity = if (owner.isPlayer) 1.0f else 0.72f
                )
                if (owner.isPlayer) {
                    addAlert("能量罩激活！宿舍门获得 3 秒无敌护盾", isDanger = false, duration = 3f)
                }
            }
        }

        val slashLife = if (raging) 0.30f else 0.34f
        state.effects.add(
            VisualEffect(
                id = nextId(),
                type = VisualEffectType.GHOST_CLAW_SLASH,
                x = doorMidX,
                y = doorMidY,
                targetX = doorMidX + g.attackSwingSign * 0.35f,
                targetY = doorMidY,
                radius = if (raging) 0.96f else 0.78f,
                colorHex = when {
                    door.shieldTimer > 0f -> 0xFF22D3EEL
                    raging -> 0xFFFF1744L
                    else -> 0xFFDC2626L
                },
                life = slashLife,
                maxLife = slashLife
            )
        )

        if (door.shieldTimer <= 0f) {
            val dmg = g.atk * (if (g.isRaging) GameBalanceConfig.GHOST_RAGE_ATK_MULT else 1f)
            door.hp = max(0f, door.hp - dmg)
            if (owner.isPlayer || state.isGhostPlayerMode) {
                spawnFloatingText(door.insidePos.x + 0.5f, door.insidePos.y + 0.2f, "-${dmg.toInt()}", 0xFFFF3B5CL)
            }
        } else {
            if (owner.isPlayer || state.isGhostPlayerMode) {
                spawnFloatingText(door.insidePos.x + 0.5f, door.insidePos.y + 0.2f, "护盾免疫", 0xFF22D3EEL)
            }
        }

        // 震撼地雷：门血量 < 15% 时引爆，炸掉猛鬼 12% 最大生命并眩晕 2s
        if ((door.hpRatio < 0.15f || door.hp <= 0f) && room.hasTech(BuildingType.BARBED_MINE)) {
            val mine = room.buildings.firstOrNull { it.type == BuildingType.BARBED_MINE }
            if (mine != null && mine.cooldownTimer <= 0f) {
                mine.cooldownTimer = GameBalanceConfig.TECH_DEFS[BuildingType.BARBED_MINE]!!.cooldownSec
                damageGhost(g.maxHp * 0.12f, sourceRoom = room, owner = owner, showPopup = true)
                state.effects.add(
                    VisualEffect(
                        id = nextId(),
                        type = VisualEffectType.MINE_BLAST,
                        x = g.x,
                        y = g.y,
                        radius = 1.45f,
                        colorHex = 0xFFFF6D00L,
                        life = 0.55f,
                        maxLife = 0.55f
                    )
                )
                spawnFloatingText(g.x, g.y - 0.6f, "地雷引爆! 眩晕2s", 0xFFFF6D00L)
                soundSink.playAt(SoundEffect.MINE_BLAST, g.x, g.y)
                if (g.hp > 0f) {
                    stunGhost(2f)
                }
            }
        }

        if (state.isGhostPlayerMode && g.hp <= 0f) return

        // 挠门获得经验并可能升级
        val xpGain = rulesPolicy.computeGhostXpGain(GameBalanceConfig.ghostDef(g.level).xpPerHit, state)
        if (state.isGhostPlayerMode && g.level < 12) {
            spawnFloatingText(g.x, g.y - 0.9f, "+${xpGain.toInt()} XP", 0xFFFFD54FL)
        }
        grantGhostXp(xpGain)

        if (door.hp <= 0f) {
            door.isBroken = true
            door.isClosed = false
            g.totalDoorsBroken += 1
            if (state.isGhostPlayerMode && g.stunTimer > 0f) {
                ghostStateBeforeStun = GhostState.ENTERING_ROOM
            } else {
                g.state = GhostState.ENTERING_ROOM
            }
            g.path.clear()
            if (state.isGhostPlayerMode) playerGhostPathTo(room.bedPos)?.let(g.path::addAll)
            soundSink.playAt(SoundEffect.DOOR_BREAK, door.outsidePos.x + 0.5f, door.outsidePos.y + 0.5f)
            addAlert("${room.label} (${owner.name}) 宿舍门已被攻破！", isDanger = true, duration = 3.5f)
        }
    }

    private fun readyTalisman(room: RoomState): BuildingInstance? =
        room.buildings.firstOrNull { it.type == BuildingType.TALISMAN_LAUNCHER && it.cooldownTimer <= 0f }

    private fun stunGhost(seconds: Float) {
        val g = state.ghost
        g.attackAnimTimer = 0f
        if (state.isGhostPlayerMode && g.state != GhostState.STUNNED) {
            ghostStateBeforeStun = g.state
            g.vx = 0f
            g.vy = 0f
        }
        g.stunTimer = max(g.stunTimer, seconds)
        g.state = GhostState.STUNNED
    }

    private fun tryTriggerGhostSkill(skill: GhostSkillType, talisman: BuildingInstance?): Boolean {
        val g = state.ghost
        if (talisman != null) {
            talisman.cooldownTimer = GameBalanceConfig.TECH_DEFS[BuildingType.TALISMAN_LAUNCHER]!!.cooldownSec
            stunGhost(3f)
            g.rageTimer = 0f
            if (skill == GhostSkillType.RAGE) g.rageCooldown = GameBalanceConfig.GHOST_RAGE_COOLDOWN
            if (skill == GhostSkillType.SHOCK) g.shockCooldown = GameBalanceConfig.GHOST_SHOCK_COOLDOWN
            state.effects.add(
                VisualEffect(
                    id = nextId(),
                    type = VisualEffectType.TALISMAN_CHARM,
                    x = g.x,
                    y = g.y,
                    radius = 1.1f,
                    colorHex = 0xFFFFD54FL,
                    life = 0.7f,
                    maxLife = 0.7f
                )
            )
            spawnFloatingText(g.x, g.y - 0.5f, "符咒打断! 眩晕3s", 0xFFFFD54FL)
            soundSink.playAt(SoundEffect.TALISMAN_CHARM, g.x, g.y)
            addAlert("符咒弹射器成功打断猛鬼【${skill.displayName}】并眩晕 3 秒！", isDanger = false, duration = 3.5f)
            return false
        }

        when (skill) {
            GhostSkillType.RAGE -> {
                g.rageTimer = GameBalanceConfig.GHOST_RAGE_DURATION
                g.rageCooldown = GameBalanceConfig.GHOST_RAGE_COOLDOWN
                soundSink.playAt(SoundEffect.GHOST_RAGE, g.x, g.y)
                spawnFloatingText(g.x, g.y - 0.5f, "狂暴!", 0xFFFF3B5CL)
                addAlert("Lv.${g.level} 猛鬼开启【狂暴】，攻速与攻击大幅提升！", isDanger = true, duration = 3.2f)
            }
            GhostSkillType.SHOCK -> {
                g.shockCooldown = GameBalanceConfig.GHOST_SHOCK_COOLDOWN
                soundSink.playAt(SoundEffect.GHOST_SHOCK, g.x, g.y)
                state.effects.add(
                    VisualEffect(
                        id = nextId(),
                        type = VisualEffectType.SHOCK_WAVE,
                        x = g.x,
                        y = g.y,
                        radius = GameBalanceConfig.GHOST_SHOCK_RANGE_TILES,
                        colorHex = 0xFF9C4DFFL,
                        life = 0.55f,
                        maxLife = 0.55f
                    )
                )
                for (r in state.rooms) {
                    if (r.hasTech(BuildingType.EMP_JAMMER)) continue
                    for (b in r.buildings) {
                        if (b.type == BuildingType.TURRET || b.type == BuildingType.FROST_TURRET || b.type == BuildingType.TESLA_COIL) {
                            val d = hypot(b.gridX + 0.5f - g.x, b.gridY + 0.5f - g.y)
                            if (d <= GameBalanceConfig.GHOST_SHOCK_RANGE_TILES) {
                                b.disabledTimer = GameBalanceConfig.GHOST_SHOCK_TURRET_DISABLE_SEC
                            }
                        }
                    }
                }
                val duration = if (state.isGhostPlayerMode) "2.5" else "3"
                addAlert("猛鬼【震撼】，周围炮台瘫痪${duration}s", isDanger = true, duration = 2.6f)
            }
        }
        return true
    }

    private fun triggerTrapNetIfPresent(roomId: Int?) {
        val room = state.roomById(roomId) ?: return
        val net = room.buildings.firstOrNull { it.type == BuildingType.TRAP_NET && it.cooldownTimer <= 0f } ?: return
        net.cooldownTimer = GameBalanceConfig.TECH_DEFS[BuildingType.TRAP_NET]!!.cooldownSec
        state.ghost.rootTimer = 2.5f
        state.effects.add(
            VisualEffect(
                id = nextId(),
                type = VisualEffectType.TRAP_NET,
                x = state.ghost.x,
                y = state.ghost.y,
                radius = 1.2f,
                colorHex = 0xFF4ADE80L,
                life = 2.5f,
                maxLife = 2.5f
            )
        )
        spawnFloatingText(state.ghost.x, state.ghost.y - 0.5f, "诱捕定身 2.5s!", 0xFF4ADE80L)
        soundSink.playAt(SoundEffect.TRAP_NET, state.ghost.x, state.ghost.y)
        addAlert("诱捕器命中逃跑猛鬼，定身 2.5 秒！", isDanger = false, duration = 2.8f)
    }

    private fun grantGhostXp(amount: Float) {
        val g = state.ghost
        if (g.level >= 12) return
        g.xp += amount
        while (g.level < 12 && g.xp >= g.xpToNext) {
            g.xp -= g.xpToNext
            g.level += 1
            g.maxLevelReached = max(g.maxLevelReached, g.level)
            val def = GameBalanceConfig.ghostDef(g.level)
            g.maxHp = def.maxHp
            g.hp = min(g.maxHp, g.hp + def.maxHp * GameBalanceConfig.GHOST_LEVEL_UP_HEAL_RATIO)
            g.atk = def.atk
            g.xpToNext = def.xpToNext
            g.moveSpeed = GameBalanceConfig.GHOST_BASE_MOVE_SPEED + def.moveSpeedBonus

            state.effects.add(
                VisualEffect(
                    id = nextId(),
                    type = VisualEffectType.LEVEL_UP_RING,
                    x = g.x,
                    y = g.y,
                    radius = 1.6f,
                    colorHex = 0xFFFF3B5CL,
                    life = 0.65f,
                    maxLife = 0.65f
                )
            )
            soundSink.playAt(SoundEffect.GHOST_ROAR, g.x, g.y)
            addAlert("猛鬼升级至 Lv.${g.level}！", isDanger = true, duration = 3.5f)
        }
    }

    private fun eliminateSurvivor(survivor: SurvivorState, room: RoomState?) {
        if (!survivor.isAlive) return
        survivor.isAlive = false
        survivor.isSleeping = false
        survivor.coinRate = 0.0
        survivor.energyRate = 0.0
        state.ghost.totalKills += 1
        if (room != null) {
            room.buildings.clear()
            room.emergencyRepairRemaining = 0f
        }
        val killXp = max(35f, GameBalanceConfig.ghostDef(state.ghost.level).xpToNext * 0.25f)
        grantGhostXp(rulesPolicy.computeGhostXpGain(killXp, state))
        val duration = GhostAttackAnimator.KILL_DURATION_SEC
        triggerGhostAttackAnimation(survivor.x, survivor.y, duration, 1.45f)
        state.effects.add(
            VisualEffect(
                id = nextId(),
                type = VisualEffectType.GHOST_CLAW_SLASH,
                x = survivor.x,
                y = survivor.y,
                targetX = survivor.x + state.ghost.attackSwingSign * 0.35f,
                targetY = survivor.y,
                radius = 1.08f,
                colorHex = 0xFFFF1744L,
                life = duration,
                maxLife = duration
            )
        )
        soundSink.playAt(SoundEffect.SURVIVOR_ELIMINATED, survivor.x, survivor.y)
        soundSink.playAt(SoundEffect.GHOST_KILL_VOICE, survivor.x, survivor.y)
        addAlert("${survivor.name} 已被猛鬼淘汰！", isDanger = true, duration = 4.0f)
    }

    private fun moveGhostAlongPath(dt: Float, speed: Float) {
        val g = state.ghost
        var budget = speed * dt
        while (budget > 0f && g.path.isNotEmpty()) {
            val next = g.path.first()
            val tx = next.x + 0.5f
            val ty = next.y + 0.5f
            val dx = tx - g.x
            val dy = ty - g.y
            val dist = hypot(dx, dy)
            if (abs(dx) > 0.01f) g.facingLeft = dx < 0f
            if (dist <= budget) {
                g.x = tx
                g.y = ty
                g.path.removeAt(0)
                budget -= dist
            } else {
                g.x += (dx / dist) * budget
                g.y += (dy / dist) * budget
                budget = 0f
            }
        }
    }

    private fun updateTurretsAndTech(dt: Float) {
        val g = state.ghost
        if (g.state == GhostState.DEAD || g.state == GhostState.WAITING) return

        for (room in state.rooms) {
            val ownerId = room.ownerSurvivorId ?: continue
            val owner = state.survivors.firstOrNull { it.id == ownerId }
            if (owner == null || !owner.isAlive) continue

            val rangeMult = if (room.hasTech(BuildingType.WATCH_TOWER)) 1.30f else 1.0f
            val rateMult = if (room.hasTech(BuildingType.PARTICLE_ACCELERATOR)) 1.40f else 1.0f

            for (b in room.buildings) {
                if (b.type == BuildingType.GUILLOTINE && b.cooldownTimer <= 0f && g.hpRatio < 0.20f && g.hp > 0f) {
                    val dist = hypot(b.gridX + 0.5f - g.x, b.gridY + 0.5f - g.y)
                    if (dist <= 6.5f) {
                        b.cooldownTimer = GameBalanceConfig.TECH_DEFS[BuildingType.GUILLOTINE]!!.cooldownSec
                        val execDmg = g.maxHp * 0.10f
                        damageGhost(execDmg, room, owner, showPopup = true, isExecute = true)
                        state.effects.add(
                            VisualEffect(
                                id = nextId(),
                                type = VisualEffectType.GUILLOTINE_SLASH,
                                x = g.x,
                                y = g.y,
                                radius = 1.1f,
                                colorHex = 0xFFFF3B5CL,
                                life = 0.45f,
                                maxLife = 0.45f
                            )
                        )
                        spawnFloatingText(g.x, g.y - 0.8f, "断头台斩杀!", 0xFFFF3B5CL)
                        soundSink.playAt(
                            SoundEffect.GUILLOTINE_SLASH,
                            g.x,
                            g.y,
                            intensity = if (owner.isPlayer) 1.0f else 0.78f
                        )
                        if (g.hp <= 0f) return
                    }
                }

                if (b.type == BuildingType.FROST_TURRET && b.disabledTimer <= 0f && b.cooldownTimer <= 0f) {
                    val cx = b.gridX + 0.5f
                    val cy = b.gridY + 0.5f
                    val dist = hypot(g.x - cx, g.y - cy)
                    if (dist <= 7.0f * rangeMult) {
                        b.cooldownTimer = 1.3f / rateMult
                        val dmg = rulesPolicy.computeTurretDamage(28f, if (owner.isPlayer) metaBonuses else MetaBonuses())
                        state.projectiles.add(
                            Projectile(
                                id = nextId(),
                                fromX = cx,
                                fromY = cy,
                                x = cx,
                                y = cy,
                                speed = 13.0f,
                                damage = dmg,
                                colorHex = 0xFF38BDF8L,
                                radius = 0.17f,
                                turretLevel = 2,
                                sourceRoomId = room.id,
                                isFrost = true
                            )
                        )
                        soundSink.playAt(
                            SoundEffect.FROST_FIRE,
                            cx,
                            cy,
                            intensity = if (owner.isPlayer) 1.0f else 0.65f
                        )
                    }
                }

                if (b.type == BuildingType.TESLA_COIL && b.disabledTimer <= 0f && b.cooldownTimer <= 0f) {
                    val cx = b.gridX + 0.5f
                    val cy = b.gridY + 0.5f
                    val dist = hypot(g.x - cx, g.y - cy)
                    if (dist <= 6.5f * rangeMult) {
                        b.cooldownTimer = 1.4f / rateMult
                        val rawDmg = max(45f, g.hp * 0.04f)
                        val dmg = rulesPolicy.computeTurretDamage(rawDmg, if (owner.isPlayer) metaBonuses else MetaBonuses())
                        damageGhost(dmg, room, owner, showPopup = owner.isPlayer)
                        state.effects.add(
                            VisualEffect(
                                id = nextId(),
                                type = VisualEffectType.TESLA_ARC,
                                x = cx,
                                y = cy,
                                targetX = g.x,
                                targetY = g.y,
                                radius = 0.25f,
                                colorHex = 0xFF22D3EEL,
                                life = 0.28f,
                                maxLife = 0.28f
                            )
                        )
                        soundSink.playAt(
                            SoundEffect.TESLA_ARC,
                            g.x,
                            g.y,
                            intensity = if (owner.isPlayer) 1.0f else 0.72f
                        )
                        if (g.hp <= 0f) return
                    }
                }

                if (b.type != BuildingType.TURRET) continue
                if (b.disabledTimer > 0f) continue

                val def = GameBalanceConfig.turretDef(b.level)
                val effectiveRange = def.rangeTiles * rangeMult
                val cx = b.gridX + 0.5f
                val cy = b.gridY + 0.5f
                val dist = hypot(g.x - cx, g.y - cy)

                if (dist <= effectiveRange) {
                    b.angleRad = atan2(g.y - cy, g.x - cx)
                    val effectiveInterval = def.fireInterval / rateMult
                    if (b.cooldownTimer <= 0f) {
                        b.cooldownTimer = effectiveInterval
                        b.lastFireElapsed = state.elapsedSeconds
                        val hasEmpCrit = room.hasTech(BuildingType.EMP_JAMMER) && random.nextFloat() < 0.20f
                        val baseDmg = rulesPolicy.computeTurretDamage(def.damage, if (owner.isPlayer) metaBonuses else MetaBonuses())
                        val dmg = if (hasEmpCrit) baseDmg * 1.8f else baseDmg
                        val color = when {
                            hasEmpCrit -> 0xFFFF6D00L
                            b.level >= 9 -> 0xFFFFD54FL
                            b.level >= 5 -> 0xFF40C4FFL
                            else -> 0xFF4ADE80L
                        }
                        state.projectiles.add(
                            Projectile(
                                id = nextId(),
                                fromX = cx,
                                fromY = cy,
                                x = cx,
                                y = cy,
                                speed = 13.5f,
                                damage = dmg,
                                colorHex = color,
                                radius = 0.14f + (b.level * 0.01f).coerceAtMost(0.10f),
                                turretLevel = b.level,
                                sourceRoomId = room.id
                            )
                        )
                        soundSink.playAt(
                            if (b.level >= 5) SoundEffect.TURRET_HEAVY_FIRE else SoundEffect.TURRET_FIRE,
                            cx,
                            cy,
                            intensity = if (owner.isPlayer) 1.0f else 0.62f
                        )
                    }
                }
            }
        }
    }

    private fun updateProjectiles(dt: Float) {
        val g = state.ghost
        val it = state.projectiles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            val dx = g.x - p.x
            val dy = g.y - p.y
            val dist = hypot(dx, dy)
            val stepDist = p.speed * dt
            if (dist <= stepDist + 0.35f) {
                val room = state.roomById(p.sourceRoomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                damageGhost(p.damage, room, owner, showPopup = owner?.isPlayer == true)
                if (p.isFrost) {
                    g.frostSlowTimer = max(g.frostSlowTimer, 2.5f)
                }

                // 取款机黑科技：炮台命中偷取金币 2 * turretLv（上限 48/发，防止后期指数通胀）
                if (room != null && owner != null && owner.isAlive && room.hasTech(BuildingType.ATM)) {
                    val stolen = (p.turretLevel * 2).coerceIn(2, 48)
                    owner.coins += stolen
                    owner.totalGoldEarned += stolen
                }

                state.effects.add(
                    VisualEffect(
                        id = nextId(),
                        type = VisualEffectType.HIT_SPARK,
                        x = g.x,
                        y = g.y,
                        radius = 0.45f,
                        colorHex = p.colorHex,
                        life = 0.18f,
                        maxLife = 0.18f
                    )
                )
                it.remove()
                if (g.hp <= 0f) return
            } else {
                p.x += (dx / dist) * stepDist
                p.y += (dy / dist) * stepDist
            }
        }
    }

    private fun damageGhost(
        amount: Float,
        sourceRoom: RoomState?,
        owner: SurvivorState?,
        showPopup: Boolean,
        isExecute: Boolean = false
    ) {
        val g = state.ghost
        if (g.state == GhostState.DEAD || amount <= 0f) return
        val effectiveAmount = if (!isExecute && g.state == GhostState.RETREATING && g.rootTimer <= 0f && g.stunTimer <= 0f) {
            amount * (1f - GameBalanceConfig.GHOST_RETREAT_DMG_REDUCTION)
        } else {
            amount
        }
        g.hp = max(0f, g.hp - effectiveAmount)
        g.hitFlashTimer = 0.12f
        if (owner != null) {
            owner.totalDamageDealt += effectiveAmount
        }
        if (effectiveAmount >= 1f && (showPopup || state.isGhostPlayerMode && effectiveAmount >= 2f)) {
            spawnFloatingText(g.x + (random.nextFloat() - 0.5f) * 0.4f, g.y - 0.35f, "-${effectiveAmount.toInt()}", 0xFFFFD54FL)
        }
        if (g.hp <= 0f) {
            g.attackAnimTimer = 0f
            g.state = GhostState.DEAD
            val killerLabel = sourceRoom?.label ?: "全宿舍"
            if (state.isGhostPlayerMode) {
                finishGhostMatch(won = false, reason = "猎梦者 Lv.${g.level} 被 $killerLabel 的防御击败！")
                return
            }
            state.phase = GamePhase.VICTORY
            state.victoryReason = "成功击杀 Lv.${g.level} 猛鬼（由 $killerLabel 致命一击）！"
            grantMatchReward(won = true)
            soundSink.play(SoundEffect.VICTORY)
        }
    }

    private fun evaluateVictoryDefeat() {
        if (state.phase != GamePhase.PLAYING) return
        if (state.isGhostPlayerMode) {
            when {
                state.ghost.hp <= 0f -> {
                    state.ghost.attackAnimTimer = 0f
                    state.ghost.state = GhostState.DEAD
                    finishGhostMatch(won = false, reason = "猎梦者 Lv.${state.ghost.level} 已被击败！")
                }
                state.aliveSurvivorsCount() == 0 -> finishGhostMatch(
                    won = true,
                    reason = "天亮前成功淘汰全部 ${state.survivors.size} 名舍友（猎梦者 Lv.${state.ghost.level}）！"
                )
                state.elapsedSeconds >= state.survivalLimitSeconds -> finishGhostMatch(
                    won = false,
                    reason = "天亮了，仍有 ${state.aliveSurvivorsCount()} 名舍友幸存。"
                )
            }
            return
        }
        if (state.ghost.hp <= 0f) {
            state.ghost.attackAnimTimer = 0f
            state.phase = GamePhase.VICTORY
            if (state.victoryReason.isBlank()) {
                state.victoryReason = "成功击杀 Lv.${state.ghost.level} 猛鬼！"
            }
            grantMatchReward(won = true)
            soundSink.play(SoundEffect.VICTORY)
            return
        }
        if (state.elapsedSeconds >= state.survivalLimitSeconds) {
            state.phase = GamePhase.VICTORY
            state.victoryReason = "坚持到天亮，全员安全幸存！"
            grantMatchReward(won = true)
            soundSink.play(SoundEffect.VICTORY)
            return
        }
        val player = state.player()
        if (player != null && !player.isAlive) {
            state.phase = GamePhase.DEFEAT
            state.victoryReason = "你被 Lv.${state.ghost.level} 猛鬼淘汰了！"
            grantMatchReward(won = false)
            soundSink.play(SoundEffect.DEFEAT)
            return
        }
        if (state.isSpectatorMode && state.aliveSurvivorsCount() == 0) {
            state.phase = GamePhase.DEFEAT
            state.victoryReason = "6 名舍友已全部被 Lv.${state.ghost.level} 猛鬼淘汰！"
            grantMatchReward(won = false)
            soundSink.play(SoundEffect.DEFEAT)
        }
    }

    private fun finishGhostMatch(won: Boolean, reason: String) {
        state.phase = if (won) GamePhase.VICTORY else GamePhase.DEFEAT
        state.victoryReason = reason
        grantMatchReward(won)
        soundSink.play(if (won) SoundEffect.VICTORY else SoundEffect.DEFEAT)
    }

    private fun grantMatchReward(won: Boolean) {
        if (state.isGhostPlayerMode) {
            val remaining = (state.survivalLimitSeconds - state.elapsedSeconds).coerceAtLeast(0f)
            state.rewardCoinsGranted = if (won) 35 + (remaining / 18f).toInt().coerceAtMost(20)
            else 10 + state.ghost.totalKills * 4
            return
        }
        if (state.isSpectatorMode) {
            state.rewardCoinsGranted = 0
            return
        }
        val base = if (won) 35 else 10
        val bonus = (state.elapsedSeconds / 30f).toInt().coerceAtMost(20)
        state.rewardCoinsGranted = base + bonus
    }

    private fun updateEffectsAndAlerts(dt: Float) {
        val ftIt = state.floatingTexts.iterator()
        while (ftIt.hasNext()) {
            val ft = ftIt.next()
            ft.life -= dt
            ft.y -= dt * 0.85f
            if (ft.life <= 0f) ftIt.remove()
        }
        val efIt = state.effects.iterator()
        while (efIt.hasNext()) {
            val ef = efIt.next()
            ef.life -= dt
            if (ef.life <= 0f) efIt.remove()
        }
        val alIt = state.alerts.iterator()
        while (alIt.hasNext()) {
            val al = alIt.next()
            al.remainingTime -= dt
            if (al.remainingTime <= 0f) alIt.remove()
        }
    }

    private fun updateCooldowns(dt: Float) {
        for (s in state.survivors) {
            if (s.repairSkillCooldown > 0f) s.repairSkillCooldown = max(0f, s.repairSkillCooldown - dt)
        }
        for (r in state.rooms) {
            val d = r.door
            if (d.shieldTimer > 0f) d.shieldTimer = max(0f, d.shieldTimer - dt)
            if (d.shieldCooldown > 0f) d.shieldCooldown = max(0f, d.shieldCooldown - dt)
            if (d.hitFlashTimer > 0f) d.hitFlashTimer = max(0f, d.hitFlashTimer - dt)
            if (d.shakeTimer > 0f) d.shakeTimer = max(0f, d.shakeTimer - dt)
            if (d.underAttackTimer > 0f) d.underAttackTimer = max(0f, d.underAttackTimer - dt)
            for (b in r.buildings) {
                if (b.cooldownTimer > 0f) b.cooldownTimer = max(0f, b.cooldownTimer - dt)
                if (b.disabledTimer > 0f) b.disabledTimer = max(0f, b.disabledTimer - dt)
            }
        }
    }

    // =========================================================================
    // 玩家与 AI 共用的原子化建造 / 升级 / 出售 / 技能接口
    // =========================================================================

    fun executeAction(survivor: SurvivorState, room: RoomState, action: SurvivorAction): Boolean {
        return when (action) {
            SurvivorAction.UpgradeBed -> tryUpgradeBed(room.id)
            SurvivorAction.UpgradeDoor -> tryUpgradeDoor(room.id)
            is SurvivorAction.Build -> tryBuild(room.id, action.type, action.pos)
            is SurvivorAction.UpgradeBuilding -> tryUpgradeBuilding(room.id, action.pos)
            is SurvivorAction.SellBuilding -> trySellBuilding(room.id, action.pos)
            SurvivorAction.UseRepairSkill -> tryUseEmergencyRepair(room.id)
            SurvivorAction.None -> false
        }
    }

    fun tryUpgradeBed(roomId: Int): Boolean {
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive || !owner.isSleeping || room.bedLevel >= 12) return false
        val next = GameBalanceConfig.bedDef(room.bedLevel + 1)
        if (room.door.level < next.requiredDoorLevel) return false
        val energyCost = next.energyCost
        if (owner.coins < next.coinCost || owner.energy < energyCost) return false

        owner.coins -= next.coinCost
        owner.energy -= energyCost
        room.bedLevel += 1
        recomputeSurvivorRates(owner, room)
        if (owner.isPlayer) {
            soundSink.play(if (room.bedLevel >= BuildingType.BED.maxLevel) SoundEffect.UPGRADE_MAX else SoundEffect.UPGRADE)
            val bx = room.bedPos.x + 0.5f
            val by = room.bedPos.y + 0.5f
            state.effects.add(
                VisualEffect(
                    id = nextId(),
                    type = VisualEffectType.LEVEL_UP_RING,
                    x = bx,
                    y = by,
                    radius = 1.15f,
                    colorHex = 0xFFFFD54FL,
                    life = 0.55f,
                    maxLife = 0.55f
                )
            )
            spawnFloatingText(bx, by - 0.3f, "升级! Lv.${room.bedLevel}", 0xFFFFD54FL)
            val after = UpgradeAdvisor.checkBed(room, owner.coins, owner.energy)
            val suffix = if (!after.canUpgrade) " · ${after.shortCloseTag()}" else ""
            addAlert("已升至 Lv.${room.bedLevel} ${next.name} (+${next.coinPerSec}金/秒)$suffix", isDanger = false, duration = 2.8f)
        }
        return true
    }

    fun tryUpgradeDoor(roomId: Int): Boolean {
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive || !owner.isSleeping || room.door.isBroken || room.door.level >= 12) return false
        val next = GameBalanceConfig.doorDef(room.door.level + 1)
        val energyCost = next.energyCost
        if (owner.coins < next.coinCost || owner.energy < energyCost) return false

        owner.coins -= next.coinCost
        owner.energy -= energyCost
        room.door.level += 1
        val doorMult = if (owner.isPlayer) metaBonuses.doorHpMultiplier else 1f
        val newMax = next.maxHp * doorMult
        room.door.maxHp = newMax
        room.door.hp = newMax // 经典核心机制：升级门自动回满血
        if (owner.isPlayer) {
            soundSink.play(if (room.door.level >= BuildingType.DOOR.maxLevel) SoundEffect.UPGRADE_MAX else SoundEffect.UPGRADE)
            val dx = room.door.insidePos.x + 0.5f
            val dy = room.door.insidePos.y + 0.5f
            state.effects.add(
                VisualEffect(
                    id = nextId(),
                    type = VisualEffectType.LEVEL_UP_RING,
                    x = dx,
                    y = dy,
                    radius = 1.15f,
                    colorHex = 0xFF4ADE80L,
                    life = 0.55f,
                    maxLife = 0.55f
                )
            )
            spawnFloatingText(dx, dy - 0.3f, "升级! Lv.${room.door.level} 满血", 0xFF4ADE80L)
            val after = UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy)
            val suffix = if (!after.canUpgrade) " · ${after.shortCloseTag()}" else ""
            addAlert("已升至 Lv.${room.door.level} ${next.name}（满血）$suffix", isDanger = false, duration = 2.8f)
        }
        return true
    }

    fun tryBuild(roomId: Int, type: BuildingType, pos: GridPos): Boolean {
        if (type == BuildingType.BED || type == BuildingType.DOOR) return false
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive || !owner.isSleeping) return false
        if (pos !in room.floorTiles || pos == room.bedPos || pos == room.door.insidePos) return false
        if (room.buildingAt(pos) != null) return false
        if (room.countType(type) >= type.maxPerRoom) return false

        val energyMult = if (owner.isPlayer) metaBonuses.energyCostMultiplier else 1f
        val (coinCost, energyCost) = GameBalanceConfig.buildCost(type, 1, energyMult)
        if (owner.coins < coinCost || owner.energy < energyCost) return false

        owner.coins -= coinCost
        owner.energy -= energyCost
        room.buildings.add(
            BuildingInstance(
                id = nextId(),
                type = type,
                gridX = pos.x,
                gridY = pos.y,
                level = 1,
                roomId = room.id
            )
        )
        recomputeSurvivorRates(owner, room)
        if (owner.isPlayer) soundSink.play(SoundEffect.BUILD)
        return true
    }

    fun tryUpgradeBuilding(roomId: Int, pos: GridPos): Boolean {
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive || !owner.isSleeping) return false
        val b = room.buildingAt(pos) ?: return false
        if (b.level >= b.type.maxLevel) return false

        val nextLevel = b.level + 1
        if (b.type == BuildingType.TURRET) {
            val tDef = GameBalanceConfig.turretDef(nextLevel)
            if (room.maxConsoleLevel() < tDef.requiredConsoleLevel) return false
        }

        val energyMult = if (owner.isPlayer) metaBonuses.energyCostMultiplier else 1f
        val (coinCost, energyCost) = GameBalanceConfig.buildCost(b.type, nextLevel, energyMult)
        if (owner.coins < coinCost || owner.energy < energyCost) return false

        owner.coins -= coinCost
        owner.energy -= energyCost
        b.level = nextLevel
        recomputeSurvivorRates(owner, room)
        if (owner.isPlayer) {
            soundSink.play(if (b.level >= b.type.maxLevel) SoundEffect.UPGRADE_MAX else SoundEffect.UPGRADE)
            val bx = b.gridX + 0.5f
            val by = b.gridY + 0.5f
            state.effects.add(
                VisualEffect(
                    id = nextId(),
                    type = VisualEffectType.LEVEL_UP_RING,
                    x = bx,
                    y = by,
                    radius = 1.15f,
                    colorHex = 0xFF40C4FFL,
                    life = 0.55f,
                    maxLife = 0.55f
                )
            )
            spawnFloatingText(bx, by - 0.3f, "升级! ${b.type.displayName} Lv.${b.level}", 0xFF40C4FFL)
            val after = UpgradeAdvisor.checkBuilding(room, b, owner.coins, owner.energy, energyMult)
            val suffix = if (!after.canUpgrade) " · ${after.shortCloseTag()}" else ""
            addAlert("已升至 ${b.type.displayName} Lv.${b.level}$suffix", isDanger = false, duration = 2.8f)
        }
        return true
    }

    fun trySellBuilding(roomId: Int, pos: GridPos): Boolean {
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive) return false
        val b = room.buildingAt(pos) ?: return false

        val energyMult = if (owner.isPlayer) metaBonuses.energyCostMultiplier else 1f
        var totalCoins = 0
        var totalEnergy = 0
        for (lv in 1..b.level) {
            val (c, e) = GameBalanceConfig.buildCost(b.type, lv, energyMult)
            totalCoins += c
            totalEnergy += e
        }
        owner.coins += (totalCoins * GameBalanceConfig.SELL_REFUND_RATIO).toInt()
        owner.energy += (totalEnergy * GameBalanceConfig.SELL_REFUND_RATIO).toInt()
        room.buildings.remove(b)
        recomputeSurvivorRates(owner, room)
        if (owner.isPlayer) soundSink.play(SoundEffect.COIN)
        return true
    }

    fun tryUseEmergencyRepair(roomId: Int): Boolean {
        val room = state.roomById(roomId) ?: return false
        val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } } ?: return false
        if (!owner.isAlive || !owner.isSleeping || room.door.isBroken) return false
        if (owner.repairSkillCooldown > 0f) return false

        owner.repairSkillCooldown = GameBalanceConfig.EMERGENCY_REPAIR_COOLDOWN
        room.emergencyRepairRemaining = GameBalanceConfig.EMERGENCY_REPAIR_DURATION
        if (owner.isPlayer) {
            soundSink.playAt(SoundEffect.REPAIR, room.door.insidePos.x + 0.5f, room.door.insidePos.y + 0.5f)
            addAlert("已开启应急维修 (+50%HP)", isDanger = false, duration = 2.5f)
        }
        return true
    }

    private fun recomputeSurvivorRates(owner: SurvivorState, room: RoomState) {
        var coinRate = rulesPolicy.computeBedIncome(room, state).toDouble()
        var energyRate = 0.0
        for (b in room.buildings) {
            if (b.type == BuildingType.COPPER_MINE) {
                coinRate += GameBalanceConfig.mineDef(b.level).coinPerSec
            } else if (b.type == BuildingType.GAME_CONSOLE) {
                energyRate += GameBalanceConfig.consoleDef(b.level).energyPerSec
            }
        }
        val totalCoins = if (coinRate > 0.0 && room.hasTech(BuildingType.GOLD_MAGNET)) {
            max(coinRate + 1.0, kotlin.math.ceil(coinRate * 1.35))
        } else {
            coinRate
        }
        owner.coinRate = totalCoins
        owner.energyRate = energyRate
    }

    private fun spawnFloatingText(x: Float, y: Float, text: String, colorHex: Long) {
        if (state.floatingTexts.size > 36) state.floatingTexts.removeAt(0)
        state.floatingTexts.add(
            FloatingText(
                id = nextId(),
                x = x,
                y = y,
                text = text,
                colorHex = colorHex,
                life = 1.0f,
                maxLife = 1.0f
            )
        )
    }

    private fun addAlert(msg: String, isDanger: Boolean, duration: Float) {
        if (state.alerts.size >= 3) state.alerts.removeAt(0)
        state.alerts.add(GameAlert(nextId(), msg, isDanger, duration))
    }
}
