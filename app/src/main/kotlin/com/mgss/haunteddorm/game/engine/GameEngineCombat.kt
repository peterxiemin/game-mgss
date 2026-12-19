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


internal fun GameEngine.updateDoorRepairs(dt: Float) {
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

internal fun GameEngine.triggerGhostAttackAnimation(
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

internal fun GameEngine.performGhostDoorAttack(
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

internal fun GameEngine.readyTalisman(room: RoomState): BuildingInstance? =
    room.buildings.firstOrNull { it.type == BuildingType.TALISMAN_LAUNCHER && it.cooldownTimer <= 0f }

internal fun GameEngine.stunGhost(seconds: Float) {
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

internal fun GameEngine.tryTriggerGhostSkill(skill: GhostSkillType, talisman: BuildingInstance?): Boolean {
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

internal fun GameEngine.triggerTrapNetIfPresent(roomId: Int?) {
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

internal fun GameEngine.grantGhostXp(amount: Float) {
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

internal fun GameEngine.eliminateSurvivor(survivor: SurvivorState, room: RoomState?) {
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

internal fun GameEngine.moveGhostAlongPath(dt: Float, speed: Float) {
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

internal const val GHOST_BLOOD_POOL_IMMUNE_RADIUS = 1.15f

internal fun GameEngine.isGhostInBloodPool(): Boolean {
    val g = state.ghost
    if (g.state == GhostState.HEALING || g.state == GhostState.WAITING) return true
    val dist = hypot(g.x - (state.ghostSpawnPos.x + 0.5f), g.y - (state.ghostSpawnPos.y + 0.5f))
    return dist <= GHOST_BLOOD_POOL_IMMUNE_RADIUS
}

internal fun GameEngine.updateTurretsAndTech(dt: Float) {
    val g = state.ghost
    if (g.state == GhostState.DEAD || g.state == GhostState.WAITING || isGhostInBloodPool()) return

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
                    b.angleRad = atan2(g.y - cy, g.x - cx)
                    b.cooldownTimer = 1.3f / rateMult
                    b.lastFireElapsed = state.elapsedSeconds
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

internal fun GameEngine.updateProjectiles(dt: Float) {
    val g = state.ghost
    val it = state.projectiles.iterator()
    while (it.hasNext()) {
        val p = it.next()
        val dx = g.x - p.x
        val dy = g.y - p.y
        val dist = hypot(dx, dy)
        val stepDist = p.speed * dt
        if (dist <= stepDist + 0.35f) {
            if (isGhostInBloodPool()) {
                it.remove()
                continue
            }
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

internal fun GameEngine.damageGhost(
    amount: Float,
    sourceRoom: RoomState?,
    owner: SurvivorState?,
    showPopup: Boolean,
    isExecute: Boolean = false
) {
    val g = state.ghost
    if (g.state == GhostState.DEAD || amount <= 0f || isGhostInBloodPool()) return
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

internal fun GameEngine.evaluateVictoryDefeat() {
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

internal fun GameEngine.finishGhostMatch(won: Boolean, reason: String) {
    state.phase = if (won) GamePhase.VICTORY else GamePhase.DEFEAT
    state.victoryReason = reason
    grantMatchReward(won)
    soundSink.play(if (won) SoundEffect.VICTORY else SoundEffect.DEFEAT)
}

internal fun GameEngine.grantMatchReward(won: Boolean) {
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

internal fun GameEngine.updateEffectsAndAlerts(dt: Float) {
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

internal fun GameEngine.updateCooldowns(dt: Float) {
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

