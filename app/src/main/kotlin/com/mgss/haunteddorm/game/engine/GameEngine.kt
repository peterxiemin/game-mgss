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
    internal val soundSink: SoundSink = NoOpSoundSink,
    internal val random: Random = Random.Default
) {
    internal val bodyRadius = 0.29f
    private val survivorStrategy: SurvivorStrategy = StrategyRegistry.getSurvivorStrategy(config.survivorStrategyId)
    internal val ghostStrategy: GhostStrategy = StrategyRegistry.getGhostStrategy(config.ghostStrategyId)
    internal val rulesPolicy: GameRulesPolicy = StrategyRegistry.getRulesPolicy(config.rulesPolicyId)

    val state: GameState

    private var nextEntityId = 1
    private var economyTickAccum = 0f
    internal var joystickDx = 0f
    internal var joystickDy = 0f
    internal var ghostManualMovement = false
    internal var ghostDepartureRoom: RoomState? = null
    internal var ghostStateBeforeStun = GhostState.PATROLLING
    internal var pathRepathTimer = 0f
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

        val shuffledSpawns = if (role == PlayerRole.SURVIVOR) {
            listOf(spawnStarts.first()) + spawnStarts.drop(1).shuffled(random)
        } else {
            spawnStarts.shuffled(random)
        }

        val survivors = mutableListOf<SurvivorState>()
        for (i in 0 until 6) {
            val isHumanPlayer = role == PlayerRole.SURVIVOR && i == 0
            val avatarIdx = if (isHumanPlayer) config.playerAvatarIndex else (i % 3)
            val startPos = shuffledSpawns[i]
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
                    aiThinkTimer = 0.05f + random.nextFloat() * 0.35f,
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

    internal fun nextId(): Int = nextEntityId++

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

    fun commandGhostAttackRoom(roomId: Int): Boolean = performCommandGhostAttackRoom(roomId)
    fun commandGhostRetreat(): Boolean = performCommandGhostRetreat()
    fun tryUsePlayerGhostSkill(skill: GhostSkillType): Boolean = performTryUsePlayerGhostSkill(skill)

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

    internal fun occupyAndSleep(survivor: SurvivorState, room: RoomState): Boolean {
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

    internal fun checkAllInBedFastForward() {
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
                s.aiThinkTimer = 0.35f + random.nextFloat() * 0.30f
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

    internal fun recomputeSurvivorRates(owner: SurvivorState, room: RoomState) {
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

    internal fun spawnFloatingText(x: Float, y: Float, text: String, colorHex: Long) {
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

    internal fun addAlert(msg: String, isDanger: Boolean, duration: Float) {
        if (state.alerts.size >= 3) state.alerts.removeAt(0)
        state.alerts.add(GameAlert(nextId(), msg, isDanger, duration))
    }
}
