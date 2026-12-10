package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.config.InMemoryKeyValueStore
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.GridPathfinder
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.TensionCalculator
import com.mgss.haunteddorm.game.model.BuildingInstance
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.PlayerRole
import com.mgss.haunteddorm.game.model.Projectile
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.TileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class GhostModeTest {
    @Test
    fun rolePersistsWithSafeFallbackAndLegacyConfigsKeepTheirRoles() {
        val keys = InMemoryKeyValueStore()
        val store = MetaProgressStore(keys)
        store.selectedAvatarIndex = 2
        assertEquals(PlayerRole.SURVIVOR, store.selectedPlayerRole)
        store.selectedPlayerRole = PlayerRole.GHOST
        assertEquals("GHOST", keys.getString("selected_player_role", ""))
        assertEquals(PlayerRole.GHOST, MetaProgressStore(keys).selectedPlayerRole)
        assertEquals(2, store.selectedAvatarIndex)
        keys.putString("selected_player_role", "unknown")
        assertEquals(PlayerRole.SURVIVOR, store.selectedPlayerRole)
        store.selectedPlayerRole = PlayerRole.SPECTATOR
        assertEquals("SURVIVOR", keys.getString("selected_player_role", ""))

        val legacyPlayer = GameEngine(MatchConfig(false, 2))
        assertEquals(PlayerRole.SURVIVOR, MatchConfig().effectivePlayerRole)
        assertEquals(2, legacyPlayer.state.player()?.avatarIndex)
        val legacySpectator = GameEngine(MatchConfig(isSpectatorMode = true))
        assertEquals(PlayerRole.SPECTATOR, legacySpectator.state.playerRole)
        assertTrue(legacySpectator.state.isSpectatorMode)
        assertNull(legacySpectator.state.player())
        assertTrue(GameEngine(MatchConfig(playerRole = PlayerRole.SPECTATOR)).state.isSpectatorMode)
        assertEquals(
            PlayerRole.SPECTATOR,
            MatchConfig(isSpectatorMode = true, playerRole = PlayerRole.GHOST).effectivePlayerRole
        )
        assertEquals(
            PlayerRole.SPECTATOR,
            MatchConfig().copy(isSpectatorMode = true).effectivePlayerRole
        )
    }

    @Test
    fun sixFairAiSurvivorsSleepAndFastForwardWhileGhostInputWaitsForMidnight() {
        val audio = RecordingSoundSink()
        val engine = ghostEngine(audio, MetaBonuses(100, 1.8f, 2f, 0.20f))
        val state = engine.state
        val ghost = state.ghost
        val start = ghost.x to ghost.y
        assertEquals(GamePhase.COUNTDOWN, state.phase)
        assertEquals(GhostState.WAITING, ghost.state)
        assertTrue(state.isGhostPlayerMode)
        assertFalse(state.isSpectatorMode)
        assertEquals(6, state.survivors.size)
        assertTrue(state.survivors.all { !it.isPlayer && it.coins == 20.0 })
        ghost.level = 5
        engine.setJoystick(1f, 1f)
        assertFalse(engine.commandGhostAttackRoom(state.rooms.first().id))
        assertFalse(engine.commandGhostRetreat())
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))

        stepUntil(engine, 20f) { state.survivors.all { it.isSleeping } }
        assertEquals(GamePhase.COUNTDOWN, state.phase)
        assertEquals(3f, state.countdownRemaining, 0.001f)
        assertEquals(start, ghost.x to ghost.y)
        stepUntil(engine, 4f) { state.phase == GamePhase.PLAYING }
        assertEquals(GhostState.PATROLLING, ghost.state)
        assertEquals(start, ghost.x to ghost.y)
        assertTrue(SoundEffect.GHOST_ROAR in audio.effects)
        assertEquals("午夜降临！点击宿舍门或推摇杆开始狩猎！", state.alerts.last().message)
        freezeAiBuilding(engine)

        assertTrue(state.rooms.all { it.door.maxHp == GameBalanceConfig.doorDef(1).maxHp })
        val room = occupiedRooms(engine).first()
        val owner = state.survivors.first { it.id == room.ownerSurvivorId }
        owner.coins = 100.0
        assertTrue(engine.tryUpgradeDoor(room.id))
        assertEquals(GameBalanceConfig.doorDef(2).maxHp, room.door.maxHp, 0.001f)
        val shieldPos = room.buildableTiles().first()
        owner.energy = 63.0
        assertFalse(engine.tryBuild(room.id, BuildingType.ENERGY_SHIELD, shieldPos))
        owner.energy = 64.0
        assertTrue(engine.tryBuild(room.id, BuildingType.ENERGY_SHIELD, shieldPos))
        assertEquals(0.0, owner.energy, 0.001)
        val turretPos = room.buildableTiles().first()
        assertTrue(engine.tryBuild(room.id, BuildingType.TURRET, turretPos))
        placeGhost(engine, turretPos)
        val hp = ghost.hp
        engine.step(0.05f)
        assertEquals(GameBalanceConfig.turretDef(1).damage, hp - ghost.hp, 0.001f)
    }

    @Test
    fun commandPathsToDoorAndEliminatesAfterBreachingWithoutDroppingValidTarget() {
        val engine = awakeEngine()
        val state = engine.state
        val ghost = state.ghost
        val room = occupiedRooms(engine).first()
        val other = occupiedRooms(engine)[1]
        val owner = state.survivors.first { it.id == room.ownerSurvivorId }
        room.door.hp = 12f
        addBuilding(room, BuildingType.GAME_CONSOLE)
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertEquals(GhostState.MOVING_TO_DOOR, ghost.state)
        assertEquals(room.door.outsidePos, ghost.path.last())
        val path = ghost.path.toList()
        val outside = other.door.outsidePos
        val originalTile = state.tiles[outside.x][outside.y]
        state.tiles[outside.x][outside.y] = TileType.WALL
        assertFalse(engine.commandGhostAttackRoom(other.id))
        state.tiles[outside.x][outside.y] = originalTile
        assertFalse(engine.commandGhostAttackRoom(state.rooms.first { it.ownerSurvivorId == null }.id))
        assertFalse(engine.commandGhostAttackRoom(-1))
        assertEquals(room.id, ghost.targetRoomId)
        assertEquals(path, ghost.path)
        stepUntil(engine, 20f) { ghost.state == GhostState.ATTACKING_DOOR }
        assertEquals(room.door.outsidePos, GridPos(ghost.x.toInt(), ghost.y.toInt()))
        stepUntil(engine, 2f) { state.floatingTexts.any { it.text == "-10" } }
        assertTrue(ghost.xp > 0f)
        stepUntil(engine, 8f) { !owner.isAlive }
        assertTrue(room.door.isBroken)
        assertTrue(room.buildings.isEmpty())
        assertEquals(1, ghost.totalDoorsBroken)
        assertEquals(1, ghost.totalKills)
        assertEquals(GhostState.PATROLLING, ghost.state)
        assertNull(ghost.targetRoomId)
    }

    @Test
    fun joystickTakesOverAndCollidesWithIntactDoorThenWalksThroughBrokenDoor() {
        val engine = awakeEngine()
        val ghost = engine.state.ghost
        val room = occupiedRooms(engine).first()
        val door = room.door
        placeGhost(engine, door.outsidePos)
        val dx = (door.insidePos.x - door.outsidePos.x).toFloat()
        val dy = (door.insidePos.y - door.outsidePos.y).toFloat()
        val other = occupiedRooms(engine)[1]
        assertTrue(engine.commandGhostAttackRoom(other.id))
        engine.setJoystick(dx, dy)
        assertEquals(GhostState.PATROLLING, ghost.state)
        assertTrue(ghost.path.isEmpty())
        val start = ghost.x to ghost.y
        engine.step(0.05f)
        val firstMove = hypot(ghost.x - start.first, ghost.y - start.second)
        assertTrue(firstMove in 0.01f..0.15f)
        repeat(25) {
            engine.step(0.05f)
            assertWalkable(engine)
        }
        assertEquals(door.outsidePos, GridPos(ghost.x.toInt(), ghost.y.toInt()))
        assertTrue(hypot(ghost.x - start.first, ghost.y - start.second) < 0.25f)
        engine.setJoystick(0f, 0f)
        engine.step(0.05f)
        assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
        assertEquals(room.id, ghost.targetRoomId)
        door.hp = 0f
        door.isBroken = true
        door.isClosed = false
        engine.setJoystick(dx, dy)
        stepUntil(engine, 1f) {
            assertWalkable(engine)
            GridPathfinder.findRoomAt(engine.state, GridPos(ghost.x.toInt(), ghost.y.toInt()))?.id == room.id
        }
        // 点已破门房间仍能沿床位路线完成淘汰。
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertEquals(GhostState.ENTERING_ROOM, ghost.state)
        stepUntil(engine, 6f) { ghost.totalKills == 1 }
    }

    @Test
    fun diagonalJoystickCannotSlipAcrossAnIntactDoorFrame() {
        val engine = awakeEngine()
        val ghost = engine.state.ghost
        val door = occupiedRooms(engine).first().door
        placeGhost(engine, door.outsidePos)
        val dx = (door.insidePos.x - door.outsidePos.x).toFloat()
        val dy = (door.insidePos.y - door.outsidePos.y).toFloat()
        for (side in listOf(-1f, 1f)) {
            placeGhost(engine, door.outsidePos)
            ghost.vx = 0f
            ghost.vy = 0f
            engine.setJoystick(dx - dy * side, dy + dx * side)
            repeat(8) {
                engine.step(0.05f)
                assertWalkable(engine)
                assertNull(GridPathfinder.findRoomAt(engine.state, GridPos(ghost.x.toInt(), ghost.y.toInt())))
            }
        }
    }

    @Test
    fun joystickInterceptsAnExposedSurvivorWithoutAutomaticallyChasing() {
        val engine = awakeEngine()
        val state = engine.state
        val ghost = state.ghost
        val prey = state.survivors.first()
        val corridor = listOf(GridPos(16, 16), GridPos(19, 16)).first {
            GridPathfinder.isWalkableTile(state, it, emptySet())
        }
        placeGhost(engine, corridor)
        prey.roomId = null
        prey.isSleeping = false
        prey.x = ghost.x
        prey.y = ghost.y
        engine.step(0.05f)
        assertTrue(prey.isAlive)
        assertEquals(GhostState.PATROLLING, ghost.state)
        engine.setJoystick(1f, 0f)
        engine.step(0.05f)
        assertFalse(prey.isAlive)
        assertEquals(1, ghost.totalKills)
    }

    @Test
    fun retreatHealsAtAltarAndCommandsCanInterruptEitherStage() {
        val audio = RecordingSoundSink()
        val engine = awakeEngine(audio)
        val state = engine.state
        val ghost = state.ghost
        val room = occupiedRooms(engine).first()
        placeGhost(engine, room.door.outsidePos)
        ghost.hp = ghost.maxHp * 0.30f
        assertTrue(engine.commandGhostRetreat())
        assertEquals(GhostState.RETREATING, ghost.state)
        assertTrue(SoundEffect.GHOST_RETREAT in audio.effects)
        val retreatHp = ghost.hp
        enqueueShot(engine, room, damage = 10f)
        engine.step(0.05f)
        assertEquals(retreatHp - 4f, ghost.hp, 0.001f)
        placeGhost(engine, room.door.outsidePos)
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
        assertTrue(engine.commandGhostRetreat())
        engine.setJoystick(1f, 0f)
        assertEquals(GhostState.PATROLLING, ghost.state)
        engine.setJoystick(0f, 0f)
        assertTrue(engine.commandGhostRetreat())
        stepUntil(engine, 20f) { ghost.state == GhostState.HEALING }
        val hp = ghost.hp
        engine.step(0.05f)
        assertEquals(hp + ghost.maxHp * 0.14f * 0.05f, ghost.hp, 0.001f)
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertEquals(GhostState.MOVING_TO_DOOR, ghost.state)
        assertTrue(engine.commandGhostRetreat())
        stepUntil(engine, 2f) { ghost.state == GhostState.HEALING }
        engine.setJoystick(1f, 0f)
        assertEquals(GhostState.PATROLLING, ghost.state)
        engine.setJoystick(0f, 0f)
        assertTrue(engine.commandGhostRetreat())
        stepUntil(engine, 10f) { ghost.state == GhostState.PATROLLING }
        assertEquals(ghost.maxHp, ghost.hp, 0.001f)
        assertTrue(state.alerts.last().message.contains("生命已回满"))
        advance(engine, 1f)
        assertNull(ghost.targetRoomId)
        assertTrue(ghost.path.isEmpty())
    }

    @Test
    fun rageAndShockRespectLevelGatesCooldownsAndJammerProtection() {
        val audio = RecordingSoundSink()
        val engine = awakeEngine(audio)
        val ghost = engine.state.ghost
        val rooms = occupiedRooms(engine)
        val room = rooms.first()
        val turret = addBuilding(room, BuildingType.TURRET)
        val frost = addBuilding(room, BuildingType.FROST_TURRET)
        val tesla = addBuilding(room, BuildingType.TESLA_COIL)
        val protectedRoom = rooms[1]
        val protected = addBuilding(protectedRoom, BuildingType.TURRET, doorPosition = true)
        addBuilding(protectedRoom, BuildingType.EMP_JAMMER)
        placeGhost(engine, room.door.outsidePos)
        ghost.level = 2
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        assertEquals(SoundEffect.UI_DENY, audio.effects.last())
        assertEquals(0f, ghost.rageCooldown, 0f)
        ghost.level = 3
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertTrue(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        assertEquals(4f, ghost.rageTimer, 0f)
        assertEquals(22f, ghost.rageCooldown, 0f)
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        val hp = room.door.hp
        engine.step(0.05f)
        engine.step(0.05f)
        assertEquals(hp - ghost.atk * 1.35f, room.door.hp, 0.001f)
        assertEquals(ghost.atkInterval * 0.65f, ghost.atkTimer, 0.001f)

        ghost.level = 4
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.SHOCK))
        assertEquals(0f, ghost.shockCooldown, 0f)
        ghost.level = 5
        // 靠近受干扰塔保护的炮台才可以验证其免疫。
        protectedRoom.buildings.remove(protected)
        val protectedNearby = protected.copy(gridX = turret.gridX, gridY = turret.gridY)
        protectedRoom.buildings.add(protectedNearby)
        placeGhost(engine, GridPos(turret.gridX, turret.gridY))
        assertTrue(engine.tryUsePlayerGhostSkill(GhostSkillType.SHOCK))
        for (building in listOf(turret, frost, tesla)) assertEquals(2.5f, building.disabledTimer, 0f)
        assertEquals(0f, protectedNearby.disabledTimer, 0f)
        assertEquals(24f, ghost.shockCooldown, 0f)
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.SHOCK))
    }

    @Test
    fun talismanInterruptsSkillAndStunBlocksAllMovementAndCasting() {
        val audio = RecordingSoundSink()
        val engine = awakeEngine(audio)
        val ghost = engine.state.ghost
        val room = occupiedRooms(engine).first()
        val talisman = addBuilding(room, BuildingType.TALISMAN_LAUNCHER, doorPosition = true)
        placeGhost(engine, room.door.outsidePos)
        ghost.level = 5
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        assertEquals(SoundEffect.TALISMAN_CHARM, audio.effects.last())
        assertEquals(3f, ghost.stunTimer, 0f)
        assertEquals(GhostState.STUNNED, ghost.state)
        assertEquals(0f, ghost.rageTimer, 0f)
        assertEquals(22f, ghost.rageCooldown, 0f)
        assertTrue(talisman.cooldownTimer > 0f)
        val position = ghost.x to ghost.y
        engine.setJoystick(1f, 1f)
        assertFalse(engine.commandGhostRetreat())
        assertFalse(engine.commandGhostAttackRoom(occupiedRooms(engine)[1].id))
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.SHOCK))
        assertEquals(0f, ghost.shockCooldown, 0f)
        advance(engine, 2.9f)
        assertEquals(position, ghost.x to ghost.y)
        assertEquals(GhostState.STUNNED, ghost.state)
        stepUntil(engine, 0.3f) { ghost.stunTimer == 0f }
        assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
        assertEquals(room.id, ghost.targetRoomId)

        placeGhost(engine, GridPos(talisman.gridX, talisman.gridY))
        ghost.state = GhostState.PATROLLING
        ghost.targetRoomId = null
        talisman.cooldownTimer = 0f
        assertFalse(engine.tryUsePlayerGhostSkill(GhostSkillType.SHOCK))
        assertEquals(3f, ghost.stunTimer, 0f)
        assertEquals(24f, ghost.shockCooldown, 0f)
    }

    @Test
    fun trapNetImmobilizesRetreatAndJoystickDepartureWhileAllowingSkills() {
        val engine = awakeEngine()
        val ghost = engine.state.ghost
        val room = occupiedRooms(engine).first()
        val net = addBuilding(room, BuildingType.TRAP_NET)
        placeGhost(engine, room.door.outsidePos)
        val atDoor = ghost.x to ghost.y
        ghost.level = 3
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertTrue(engine.commandGhostRetreat())
        assertEquals(GhostState.RETREATING, ghost.state)
        assertEquals(2.5f, ghost.rootTimer, 0f)
        assertTrue(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        val trappedHp = ghost.hp
        enqueueShot(engine, room, damage = 10f)
        engine.step(0.05f)
        assertEquals(trappedHp - 10f, ghost.hp, 0.001f)
        advance(engine, 2.35f)
        assertEquals(atDoor, ghost.x to ghost.y)
        assertTrue(net.cooldownTimer > 0f)
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine, 0.3f) { ghost.rootTimer == 0f }
        net.cooldownTimer = 0f

        val door = room.door
        val dx = (door.outsidePos.x - door.insidePos.x).toFloat()
        val dy = (door.outsidePos.y - door.insidePos.y).toFloat()
        engine.setJoystick(dx, dy)
        engine.step(0.05f)
        assertEquals(2.5f, ghost.rootTimer, 0f)
        assertEquals(atDoor, ghost.x to ghost.y)
        assertTrue(net.cooldownTimer > 0f)

        engine.setJoystick(0f, 0f)
        stepUntil(engine, 2.6f) { ghost.state == GhostState.ATTACKING_DOOR }
        net.cooldownTimer = 0f
        val newTarget = occupiedRooms(engine)[1]
        assertTrue(engine.commandGhostAttackRoom(newTarget.id))
        assertEquals(newTarget.id, ghost.targetRoomId)
        assertEquals(2.5f, ghost.rootTimer, 0f)
    }

    @Test
    fun winAfterSixBreachesPaysTimeBonusAndPlaysVictoryOnce() {
        val audio = RecordingSoundSink()
        val engine = awakeEngine(audio)
        val state = engine.state
        for (room in occupiedRooms(engine)) {
            val kills = state.ghost.totalKills
            room.door.hp = 1f
            assertTrue(engine.commandGhostAttackRoom(room.id))
            stepUntil(engine, 24f) { state.ghost.totalKills == kills + 1 }
        }
        assertEquals(GamePhase.VICTORY, state.phase)
        assertEquals(0, state.aliveSurvivorsCount())
        assertEquals(6, state.ghost.totalDoorsBroken)
        assertEquals(35 + ((state.survivalLimitSeconds - state.elapsedSeconds) / 18f).toInt().coerceAtMost(20), state.rewardCoinsGranted)
        advance(engine, 1f)
        assertEquals(1, audio.effects.count { it == SoundEffect.VICTORY })
    }

    @Test
    fun fatalTurretShotAndDawnBothPayTheKillBasedDefeatReward() {
        val audio = RecordingSoundSink()
        val engine = awakeEngine(audio)
        val state = engine.state
        val room = occupiedRooms(engine).first()
        room.door.hp = 1f
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine, 24f) { state.ghost.totalKills == 1 }

        val g = state.ghost
        val shooter = occupiedRooms(engine)[1]
        enqueueShot(engine, shooter, g.hp + 1f)
        engine.step(0.05f)
        assertEquals(GhostState.DEAD, g.state)
        assertEquals(GamePhase.DEFEAT, state.phase)
        assertEquals(14, state.rewardCoinsGranted)
        assertEquals(SoundEffect.DEFEAT, audio.effects.last())

        val late = awakeEngine(audio)
        late.state.elapsedSeconds = late.state.survivalLimitSeconds - 0.01f
        late.step(0.05f)
        assertEquals(GamePhase.DEFEAT, late.state.phase)
        assertEquals(10, late.state.rewardCoinsGranted)
        assertTrue(late.state.victoryReason.contains("天亮"))
        assertEquals(SoundEffect.DEFEAT, audio.effects.last())
    }

    @Test
    fun headlessMatchRuns240SecondsAndGhostTensionReflectsRiskAndDawn() {
        val engine = ghostEngine()
        val state = engine.state
        assertEquals(0f, TensionCalculator.compute(state), 0f)
        state.countdownRemaining = 1.75f
        assertEquals(0.14f, TensionCalculator.compute(state), 0.001f)
        state.countdownRemaining = 0f
        assertEquals(0.28f, TensionCalculator.compute(state), 0.001f)
        engine.step(0.05f)
        val g = state.ghost
        val start = g.x to g.y
        repeat(4800) {
            engine.step(0.05f)
            assertTrue(g.x.isFinite() && g.y.isFinite() && g.hp.isFinite() && g.xp.isFinite())
            assertTrue(state.survivors.all { it.coins.isFinite() && it.energy.isFinite() })
            assertTrue(TensionCalculator.compute(state) in 0f..1f)
        }
        assertEquals(GamePhase.PLAYING, state.phase)
        assertEquals(240f, state.elapsedSeconds, 0.03f)
        assertEquals(start, g.x to g.y)
        assertEquals(GhostState.PATROLLING, g.state)
        assertEquals(0, g.totalKills)
        assertNull(g.targetRoomId)
        assertEquals(0f, g.rageCooldown, 0f)
        assertEquals(0f, g.shockCooldown, 0f)
        assertNotNull(state.survivors.first().roomId)

        val quiet = TensionCalculator.compute(state)
        g.hp = g.maxHp * 0.10f
        g.hitFlashTimer = 0.12f
        val hurt = TensionCalculator.compute(state)
        assertTrue(hurt > quiet)
        g.rootTimer = 2.5f
        val controlled = TensionCalculator.compute(state)
        assertTrue(controlled > hurt)
        state.elapsedSeconds = state.survivalLimitSeconds - 5f
        assertTrue(TensionCalculator.compute(state, state.survivors.first().id) in controlled..1f)
        state.phase = GamePhase.DEFEAT
        assertEquals(0f, TensionCalculator.compute(state), 0f)
    }

    @Test
    fun joystickPushingIntoIntactDoorAttacksWithoutReleasing() {
        val engine = awakeEngine()
        val state = engine.state
        val ghost = state.ghost
        val room = occupiedRooms(engine).first()
        val door = room.door
        placeGhost(engine, door.outsidePos)
        val initialHp = door.hp
        val dx = (door.insidePos.x - door.outsidePos.x).toFloat()
        val dy = (door.insidePos.y - door.outsidePos.y).toFloat()

        engine.setJoystick(dx, dy)
        advance(engine, 2.0f)
        assertWalkable(engine)
        assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
        assertEquals(room.id, ghost.targetRoomId)
        assertTrue(door.hp < initialHp)
        assertTrue(ghost.xp > 0f)

        engine.setJoystick(-dx, -dy)
        advance(engine, 0.2f)
        assertEquals(GhostState.PATROLLING, ghost.state)
        assertNull(ghost.targetRoomId)
    }

    @Test
    fun joystickReleaseNearDoorSnapsWithinForgivingRadiusAndEntersBrokenRoom() {
        val engine = awakeEngine()
        val state = engine.state
        val ghost = state.ghost
        val rooms = occupiedRooms(engine)
        val room = rooms.first()
        val outside = room.door.outsidePos
        val adjacent = listOf(
            GridPos(outside.x + 1, outside.y),
            GridPos(outside.x - 1, outside.y),
            GridPos(outside.x, outside.y + 1),
            GridPos(outside.x, outside.y - 1)
        ).first {
            GridPathfinder.isWalkableTile(state, it, emptySet()) &&
                GridPathfinder.findPath(state, it, outside).size == 1
        }
        placeGhost(engine, adjacent)
        val initialHp = room.door.hp
        engine.setJoystick(1f, 0f)
        engine.setJoystick(0f, 0f)
        engine.step(0.05f)
        assertTrue(ghost.state == GhostState.MOVING_TO_DOOR || ghost.state == GhostState.ATTACKING_DOOR)
        assertEquals(room.id, ghost.targetRoomId)
        stepUntil(engine, 2.5f) { ghost.state == GhostState.ATTACKING_DOOR && room.door.hp < initialHp }

        val brokenRoom = rooms[1]
        brokenRoom.door.hp = 0f
        brokenRoom.door.isBroken = true
        brokenRoom.door.isClosed = false
        placeGhost(engine, brokenRoom.door.outsidePos)
        engine.setJoystick(1f, 0f)
        engine.setJoystick(0f, 0f)
        engine.step(0.05f)
        assertEquals(GhostState.ENTERING_ROOM, ghost.state)
        assertEquals(brokenRoom.id, ghost.targetRoomId)
        stepUntil(engine, 6.0f) {
            state.survivors.none { it.id == brokenRoom.ownerSurvivorId && it.isAlive }
        }
    }

    @Test
    fun movingToDoorAtTileEdgeDoesNotStallAndAttacksDoor() {
        val engine = awakeEngine()
        val ghost = engine.state.ghost
        val room = occupiedRooms(engine).first()
        val outside = room.door.outsidePos
        val initialHp = room.door.hp
        ghost.x = outside.x + 0.02f
        ghost.y = outside.y + 0.02f
        ghost.state = GhostState.MOVING_TO_DOOR
        ghost.targetRoomId = room.id
        ghost.path.clear()
        stepUntil(engine, 2.0f) { ghost.state == GhostState.ATTACKING_DOOR && room.door.hp < initialHp }
        assertWalkable(engine)
    }

    @Test
    fun commandingEmptyRoomReturnsFalseAndShowsHintAlert() {
        val engine = awakeEngine()
        val emptyRoom = engine.state.rooms.first { it.ownerSurvivorId == null }
        assertFalse(engine.commandGhostAttackRoom(emptyRoom.id))
        assertTrue(engine.state.alerts.lastOrNull()?.message?.contains("空房间") == true)
    }

    private fun ghostEngine(audio: RecordingSoundSink = RecordingSoundSink(), bonuses: MetaBonuses = MetaBonuses()) =
        GameEngine(MatchConfig(playerRole = PlayerRole.GHOST), bonuses, audio, random = Random(17))

    private fun awakeEngine(audio: RecordingSoundSink = RecordingSoundSink()): GameEngine =
        ghostEngine(audio).also { engine ->
            stepUntil(engine, 33f) { engine.state.phase == GamePhase.PLAYING }
            freezeAiBuilding(engine)
        }

    private fun freezeAiBuilding(engine: GameEngine) {
        engine.state.survivors.forEach { it.aiThinkTimer = Float.MAX_VALUE }
    }

    private fun occupiedRooms(engine: GameEngine) = engine.state.rooms.filter { it.ownerSurvivorId != null }

    private fun placeGhost(engine: GameEngine, at: GridPos) {
        engine.state.ghost.x = at.x + 0.5f
        engine.state.ghost.y = at.y + 0.5f
    }

    private fun assertWalkable(engine: GameEngine) {
        val state = engine.state
        assertTrue(GridPathfinder.isPositionWalkable(state, state.ghost.x, state.ghost.y, 0.29f, emptySet()))
    }

    private fun addBuilding(room: RoomState, type: BuildingType, doorPosition: Boolean = false): BuildingInstance {
        val position = if (doorPosition) room.door.insidePos else room.buildableTiles().first()
        return BuildingInstance(room.buildings.size + 100, type, position.x, position.y, roomId = room.id)
            .also(room.buildings::add)
    }

    private fun enqueueShot(engine: GameEngine, room: RoomState, damage: Float) {
        val state = engine.state
        val g = state.ghost
        state.projectiles.add(
            Projectile(999, g.x, g.y, g.x, g.y, 13.5f, damage, 0xFF4ADE80, 0.15f, 1, room.id)
        )
    }

    private fun advance(engine: GameEngine, seconds: Float) {
        repeat((seconds / 0.05f).toInt()) { engine.step(0.05f) }
    }

    private fun stepUntil(engine: GameEngine, seconds: Float, condition: () -> Boolean) {
        repeat((seconds / 0.05f).toInt()) {
            if (condition()) return
            engine.step(0.05f)
        }
        assertTrue("Condition not reached within ${seconds}s", condition())
    }

    private class RecordingSoundSink : SoundSink {
        val effects = mutableListOf<SoundEffect>()
        override var isMuted = false
        override var isSfxEnabled = true
        override var isBgmEnabled = true
        override var sfxVolume = 1f
        override var bgmVolume = 1f

        override fun play(effect: SoundEffect) {
            effects += effect
        }
    }
}
