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


internal fun GameEngine.performCommandGhostAttackRoom(roomId: Int): Boolean {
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

internal fun GameEngine.performCommandGhostRetreat(): Boolean {
    if (!canCommandPlayerGhost()) return false
    val g = state.ghost
    if (g.state == GhostState.RETREATING || g.state == GhostState.HEALING) {
        g.attackAnimTimer = 0f
        return true
    }
    val path = playerGhostPathTo(state.ghostSpawnPos) ?: return false
    if (g.state == GhostState.ATTACKING_DOOR) triggerTrapNetIfPresent(g.targetRoomId)
    setPlayerGhostAction(GhostState.RETREATING, roomId = null, path = path)
    g.attackAnimTimer = 0f
    soundSink.playAt(SoundEffect.GHOST_RETREAT, g.x, g.y)
    if (g.rootTimer <= 0f) addAlert("返回祭坛回血 · 点门或推摇杆可中断", isDanger = false, duration = 2.8f)
    return true
}

internal fun GameEngine.performTryUsePlayerGhostSkill(skill: GhostSkillType): Boolean {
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

internal fun GameEngine.canCommandPlayerGhost(): Boolean {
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

internal fun GameEngine.roomHasLivingOwner(room: RoomState): Boolean =
    state.survivors.any { it.id == room.ownerSurvivorId && it.isAlive }

internal fun GameEngine.playerGhostPathTo(dest: GridPos): List<GridPos>? {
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

internal fun GameEngine.setPlayerGhostAction(nextState: GhostState, roomId: Int?, path: List<GridPos>) {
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

internal fun GameEngine.takeManualGhostControl() {
    if (ghostManualMovement) return
    val g = state.ghost
    ghostDepartureRoom = state.roomById(g.targetRoomId)?.takeIf { g.state == GhostState.ATTACKING_DOOR }
    ghostManualMovement = true
    g.state = GhostState.PATROLLING
    g.targetRoomId = null
    g.attackDurationOnCurrentDoor = 0f
    g.path.clear()
}

internal fun GameEngine.updateGhost(dt: Float) {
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
            val chosen = ghostStrategy.chooseTargetRoom(g, state, random)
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
                if (!playerControlled) {
                    g.previousSiegeRoomId = g.lastSiegeRoomId
                    g.lastSiegeRoomId = room.id
                    g.siegeLimitSeconds = 12f + random.nextFloat() * 6f
                }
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

            // 僵持时转移，但保留残门追击和最后一间宿舍的决战。
            if (!playerControlled && g.attackDurationOnCurrentDoor >= g.siegeLimitSeconds &&
                room.door.hpRatio > 0.45f && state.aliveSurvivorsCount() > 1
            ) {
                triggerTrapNetIfPresent(room.id)
                g.targetRoomId = null
                g.attackDurationOnCurrentDoor = 0f
                g.attackAnimTimer = 0f
                g.state = GhostState.PATROLLING
                return
            }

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

internal fun GameEngine.updatePlayerGhostMovement(dt: Float, speed: Float): Boolean {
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

internal fun GameEngine.findPushAttackDoorRoom(dx: Float, dy: Float): RoomState? {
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

internal fun GameEngine.findSnapRoomOnJoystickRelease(): RoomState? {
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

internal fun GameEngine.isGhostPositionWalkable(x: Float, y: Float): Boolean =
    GridPathfinder.isPositionWalkable(state, x, y, bodyRadius, emptySet())

// 贴墙二分逼近，兼顾连续移动与门框碰撞。
internal inline fun GameEngine.approachWalkableAxis(from: Float, to: Float, walkable: (Float) -> Boolean): Float {
    if (walkable(to)) return to
    var near = from
    var far = to
    repeat(4) {
        val mid = (near + far) * 0.5f
        if (walkable(mid)) near = mid else far = mid
    }
    return near
}

