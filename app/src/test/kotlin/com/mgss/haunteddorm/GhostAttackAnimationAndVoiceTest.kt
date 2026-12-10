package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.GhostAttackAnimator
import com.mgss.haunteddorm.game.engine.GhostAttackPose
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.model.BuildingInstance
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.PlayerRole
import com.mgss.haunteddorm.game.model.Projectile
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.VisualEffectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class GhostAttackAnimationAndVoiceTest {
    @Test
    fun poseUsesThreePhasesAndReturnsSmoothlyToNeutral() {
        val ghost = GameEngine().state.ghost
        assertEquals(GhostAttackPose(), GhostAttackAnimator.computePose(ghost))
        ghost.attackTargetX = ghost.x + 1f
        ghost.attackTargetY = ghost.y
        ghost.attackAnimDuration = 1f
        fun sample(p: Float): GhostAttackPose {
            ghost.attackAnimTimer = 1f - p
            return GhostAttackAnimator.computePose(ghost)
        }

        val windup = sample(0.11f)
        assertTrue(windup.offsetXTiles < 0f)
        assertTrue(windup.forwardTiltDeg < 0f)
        assertTrue(windup.scaleX < 1f && windup.scaleY > 1f)
        assertFalse(windup.useAttackSprite)
        assertEquals(0f, windup.slashGlowAlpha, 0f)

        val strike = sample(0.40f)
        assertEquals(strike, sample(0.40f))
        assertTrue(strike.offsetXTiles > 0f && strike.offsetYTiles > 0f)
        assertTrue(strike.forwardTiltDeg > 0f)
        assertTrue(strike.scaleX > 1f && strike.scaleY < 1f)
        assertTrue(strike.useAttackSprite && strike.slashGlowAlpha > 0f)

        val recover = sample(0.70f)
        assertFalse(recover.useAttackSprite)
        assertEquals(0f, recover.slashGlowAlpha, 0f)
        assertTrue(recover.offsetXTiles in 0f..strike.offsetXTiles)
        assertTrue(abs(sample(0.99f).forwardTiltDeg) < abs(recover.forwardTiltDeg))
        assertEquals(GhostAttackPose(), sample(1f))

        for (boundary in listOf(0.22f, 0.62f)) {
            val before = sample(boundary - 0.001f)
            val after = sample(boundary + 0.001f)
            assertTrue(hypot(after.offsetXTiles - before.offsetXTiles, after.offsetYTiles - before.offsetYTiles) < 0.002f)
            assertEquals(before.forwardTiltDeg, after.forwardTiltDeg, 0.05f)
            assertEquals(before.scaleX, after.scaleX, 0.002f)
            assertEquals(before.scaleY, after.scaleY, 0.002f)
            assertTrue(before.useAttackSprite != after.useAttackSprite)
        }

        ghost.attackAnimTimer = 1f
        ghost.attackAnimDuration = 0f
        assertEquals(GhostAttackPose(), GhostAttackAnimator.computePose(ghost))
    }

    @Test
    fun strongerAttacksLungeFartherAndDiagonalSweepRespectsTheLimit() {
        val ghost = GameEngine().state.ghost
        ghost.attackTargetX = ghost.x + 3f
        ghost.attackTargetY = ghost.y - 4f
        ghost.attackAnimTimer = ghost.attackAnimDuration * 0.60f
        val originalX = ghost.x
        val originalY = ghost.y
        val normal = GhostAttackAnimator.computePose(ghost)
        ghost.attackIntensity = 1.35f
        val rage = GhostAttackAnimator.computePose(ghost)
        ghost.attackIntensity = 1.45f
        val kill = GhostAttackAnimator.computePose(ghost)
        assertTrue(lungeLength(normal) < lungeLength(rage) && lungeLength(rage) < lungeLength(kill))
        assertTrue(normal.forwardTiltDeg < rage.forwardTiltDeg && rage.forwardTiltDeg < kill.forwardTiltDeg)

        ghost.attackIntensity = 100f
        for (swing in listOf(-1f, 1f)) {
            ghost.attackSwingSign = swing
            val clamped = GhostAttackAnimator.computePose(ghost)
            assertTrue(lungeLength(clamped) <= GhostAttackAnimator.MAX_LUNGE_TILES)
            assertEquals(GhostAttackAnimator.MAX_LUNGE_TILES, lungeLength(clamped), 0.0001f)
            assertTrue(clamped.offsetXTiles * 0.6f - clamped.offsetYTiles * 0.8f > 0f)
            assertTrue(swing * (clamped.offsetXTiles * 0.8f + clamped.offsetYTiles * 0.6f) > 0f)
        }
        assertEquals(originalX, ghost.x, 0f)
        assertEquals(originalY, ghost.y, 0f)

        ghost.attackTargetX = ghost.x
        ghost.attackTargetY = ghost.y
        ghost.facingLeft = true
        assertTrue(GhostAttackAnimator.computePose(ghost).offsetXTiles < 0f)
        ghost.facingLeft = false
        assertTrue(GhostAttackAnimator.computePose(ghost).offsetXTiles > 0f)
    }

    @Test
    fun classicAndSpectatorAiAttackThroughTheirNormalHunt() {
        for (role in listOf(PlayerRole.SURVIVOR, PlayerRole.SPECTATOR)) {
            val sink = AttackSoundSink()
            val engine = awakeEngine(sink, role)
            stepUntil(engine) { sink.calls.any { it.effect == SoundEffect.GHOST_ATTACK } }
            val room = engine.state.roomById(engine.state.ghost.targetRoomId)!!
            assertEquals(GhostState.ATTACKING_DOOR, engine.state.ghost.state)
            assertDoorHit(engine, room, sink)
        }
    }

    @Test
    fun tappedDoorAttacksAlternateSwingAndExpireBetweenHits() {
        val sink = AttackSoundSink()
        val engine = awakeEngine(sink)
        val room = placeAtOccupiedDoor(engine)
        val ghost = engine.state.ghost
        val hpBefore = room.door.hp
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { ghost.isAttackAnimating }
        assertDoorHit(engine, room, sink)
        assertEquals(0.34f, ghost.attackAnimDuration, 0f)
        assertEquals(ghost.attackAnimDuration, ghost.attackAnimTimer, 0f)
        assertEquals(-1f, ghost.attackSwingSign, 0f)
        assertTrue(room.door.hp < hpBefore)

        engine.step(0.05f)
        assertEquals(0.29f, ghost.attackAnimTimer, 0.0001f)
        repeat(6) { engine.step(0.05f) }
        assertEquals(0f, ghost.attackAnimTimer, 0f)
        assertEquals(GhostAttackPose(), GhostAttackAnimator.computePose(ghost))
        stepUntil(engine) { ghost.isAttackAnimating }
        assertEquals(1f, ghost.attackSwingSign, 0f)
        assertDoorHit(engine, room, sink)
        assertEquals(2, sink.calls.count { it.effect == SoundEffect.GHOST_ATTACK })
    }

    @Test
    fun pushingIntoIntactDoorAttacksWithoutReleasingTheJoystick() {
        val sink = AttackSoundSink()
        val engine = awakeEngine(sink)
        val room = placeAtOccupiedDoor(engine)
        val door = room.door
        engine.setJoystick(
            (door.insidePos.x - door.outsidePos.x).toFloat(),
            (door.insidePos.y - door.outsidePos.y).toFloat()
        )
        stepUntil(engine) { engine.state.ghost.isAttackAnimating }
        assertEquals(GhostState.ATTACKING_DOOR, engine.state.ghost.state)
        assertEquals(room.id, engine.state.ghost.targetRoomId)
        assertDoorHit(engine, room, sink)
    }

    @Test
    fun rageChangesSlashAndCapsDurationUsingTheEffectiveAttackInterval() {
        val sink = AttackSoundSink()
        val engine = awakeEngine(sink)
        val room = placeAtOccupiedDoor(engine)
        val ghost = engine.state.ghost
        ghost.level = GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL
        ghost.atkInterval = 0.34f
        assertTrue(engine.commandGhostAttackRoom(room.id))
        assertTrue(engine.tryUsePlayerGhostSkill(GhostSkillType.RAGE))
        stepUntil(engine) { ghost.isAttackAnimating }
        assertDoorHit(engine, room, sink, radius = 0.96f, color = 0xFFFF1744L, life = 0.30f, intensity = 1f)
        assertEquals(1.35f, ghost.attackIntensity, 0f)
        assertEquals(0.34f * 0.65f * 0.92f, ghost.attackAnimDuration, 0.0001f)
        assertTrue(ghost.attackAnimDuration < GhostAttackAnimator.RAGE_DURATION_SEC)
    }

    @Test
    fun shieldActivationMakesTheBlockedAttackSlashCyan() {
        val sink = AttackSoundSink()
        val engine = awakeEngine(sink)
        val room = placeAtOccupiedDoor(engine)
        addDoorTech(room, BuildingType.ENERGY_SHIELD)
        room.door.hp = room.door.maxHp * 0.25f
        val hpBefore = room.door.hp
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { engine.state.ghost.isAttackAnimating }
        assertTrue(room.door.shieldTimer > 0f)
        assertEquals(hpBefore, room.door.hp, 0f)
        assertDoorHit(engine, room, sink, color = 0xFF22D3EEL)
    }

    @Test
    fun breakingADoorAndReachingItsOccupantPlaysTheSpatialKillVoice() {
        val sink = AttackSoundSink()
        val engine = awakeEngine(sink)
        val room = placeAtOccupiedDoor(engine)
        val survivor = engine.state.survivors.single { it.id == room.ownerSurvivorId }
        val ghost = engine.state.ghost
        room.door.hp = 1f
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { room.door.isBroken }
        assertTrue(survivor.isAlive)
        assertDoorHit(engine, room, sink)

        stepUntil(engine) { !survivor.isAlive }
        assertEquals(1f, ghost.attackSwingSign, 0f)
        assertEquals(1.45f, ghost.attackIntensity, 0f)
        assertEquals(0.42f, ghost.attackAnimTimer, 0f)
        assertSlash(engine, survivor.x, survivor.y, radius = 1.08f, color = 0xFFFF1744L, life = 0.42f)
        assertEquals(SpatialCall(SoundEffect.SURVIVOR_ELIMINATED, survivor.x, survivor.y, 1f), sink.calls.takeLast(2).first())
        assertEquals(SpatialCall(SoundEffect.GHOST_KILL_VOICE, survivor.x, survivor.y, 1f), sink.calls.last())
    }

    @Test
    fun mineStunAndPlayerRetreatClearThePoseImmediately() {
        val engine = awakeEngine()
        val room = placeAtOccupiedDoor(engine)
        val ghost = engine.state.ghost
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { ghost.isAttackAnimating }
        assertTrue(engine.commandGhostRetreat())
        assertEquals(0f, ghost.attackAnimTimer, 0f)

        addDoorTech(room, BuildingType.BARBED_MINE)
        room.door.hp = room.door.maxHp * 0.14f
        ghost.atk = 1f
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { ghost.stunTimer > 0f }
        assertEquals(GhostState.STUNNED, ghost.state)
        assertEquals(0f, ghost.attackAnimTimer, 0f)
        assertTrue(engine.state.effects.any { it.type == VisualEffectType.GHOST_CLAW_SLASH })
    }

    @Test
    fun blockedGhostStatesAndActiveStunTimerClearThePoseDuringUpdate() {
        val engine = awakeEngine()
        val ghost = engine.state.ghost
        for (state in listOf(GhostState.STUNNED, GhostState.RETREATING, GhostState.HEALING, GhostState.DEAD)) {
            ghost.state = state
            ghost.attackAnimTimer = 0.30f
            engine.step(0.05f)
            assertEquals("Animation should clear in $state", 0f, ghost.attackAnimTimer, 0f)
        }

        ghost.state = GhostState.PATROLLING
        ghost.stunTimer = 0.10f
        ghost.attackAnimTimer = 0.30f
        engine.step(0.05f)
        assertEquals(GhostState.STUNNED, ghost.state)
        assertEquals(0f, ghost.attackAnimTimer, 0f)
    }

    @Test
    fun lethalProjectileClearsThePoseInTheSameTickTheMatchEnds() {
        val engine = awakeEngine()
        val room = placeAtOccupiedDoor(engine)
        val ghost = engine.state.ghost
        assertTrue(engine.commandGhostAttackRoom(room.id))
        stepUntil(engine) { ghost.isAttackAnimating }
        engine.state.projectiles.add(
            Projectile(999, ghost.x, ghost.y, ghost.x, ghost.y, 13.5f, ghost.hp + 1f, 0xFF4ADE80L, 0.15f, 1, room.id)
        )
        engine.step(0.05f)
        assertEquals(GamePhase.DEFEAT, engine.state.phase)
        assertEquals(GhostState.DEAD, ghost.state)
        assertEquals(0f, ghost.attackAnimTimer, 0f)
    }

    private fun lungeLength(pose: GhostAttackPose) = hypot(pose.offsetXTiles, pose.offsetYTiles)

    private fun awakeEngine(sink: AttackSoundSink = AttackSoundSink(), role: PlayerRole = PlayerRole.GHOST): GameEngine {
        val engine = GameEngine(MatchConfig(playerRole = role), soundSink = sink, random = Random(17))
        engine.state.player()?.let { player ->
            val bed = engine.state.rooms.first { it.label == "B2" }.bedPos
            player.x = bed.x + 0.5f
            player.y = bed.y + 0.5f
            assertTrue(engine.enterBedInCurrentRoom())
        }
        stepUntil(engine, maxSteps = 660) { engine.state.phase == GamePhase.PLAYING }
        engine.state.survivors.forEach {
            assertTrue(it.isSleeping)
            it.aiThinkTimer = Float.MAX_VALUE
        }
        return engine
    }

    private fun placeAtOccupiedDoor(engine: GameEngine): RoomState {
        val room = engine.state.rooms.first {
            it.ownerSurvivorId != null && it.door.insidePos.x != it.door.outsidePos.x
        }
        engine.state.ghost.x = room.door.outsidePos.x + 0.5f
        engine.state.ghost.y = room.door.outsidePos.y + 0.5f
        return room
    }

    private fun addDoorTech(room: RoomState, type: BuildingType) {
        val pos = room.door.insidePos
        room.buildings.add(BuildingInstance(999, type, pos.x, pos.y, roomId = room.id))
    }

    private fun assertDoorHit(
        engine: GameEngine,
        room: RoomState,
        sink: AttackSoundSink,
        radius: Float = 0.78f,
        color: Long = 0xFFDC2626L,
        life: Float = 0.34f,
        intensity: Float = 0.92f
    ) {
        val door = room.door
        val ghost = engine.state.ghost
        val x = (door.insidePos.x + door.outsidePos.x) * 0.5f + 0.5f
        val y = (door.insidePos.y + door.outsidePos.y) * 0.5f + 0.5f
        assertSlash(engine, x, y, radius, color, life)
        if (abs(x - ghost.x) > 0.05f) assertEquals(x < ghost.x, ghost.facingLeft)
        val attackIndex = sink.calls.indexOfLast { it.effect == SoundEffect.GHOST_ATTACK }
        assertTrue(attackIndex > 0)
        assertEquals(SpatialCall(SoundEffect.DOOR_SCRATCH, door.outsidePos.x + 0.5f, door.outsidePos.y + 0.5f, 1f), sink.calls[attackIndex - 1])
        assertEquals(SpatialCall(SoundEffect.GHOST_ATTACK, ghost.x, ghost.y, intensity), sink.calls[attackIndex])
    }

    private fun assertSlash(engine: GameEngine, x: Float, y: Float, radius: Float, color: Long, life: Float) {
        val ghost = engine.state.ghost
        assertTrue(ghost.isAttackAnimating)
        assertEquals(x, ghost.attackTargetX, 0f)
        assertEquals(y, ghost.attackTargetY, 0f)
        val slash = engine.state.effects.last { it.type == VisualEffectType.GHOST_CLAW_SLASH }
        assertEquals(x, slash.x, 0f)
        assertEquals(y, slash.y, 0f)
        assertEquals(x + ghost.attackSwingSign * 0.35f, slash.targetX, 0f)
        assertEquals(y, slash.targetY, 0f)
        assertEquals(radius, slash.radius, 0f)
        assertEquals(color, slash.colorHex)
        assertEquals(life, slash.life, 0f)
        assertEquals(life, slash.maxLife, 0f)
    }

    private fun stepUntil(engine: GameEngine, maxSteps: Int = 400, reached: () -> Boolean) {
        repeat(maxSteps) {
            if (reached()) return
            engine.step(0.05f)
        }
        assertTrue("Condition was not reached after $maxSteps simulation steps", reached())
    }

    private data class SpatialCall(val effect: SoundEffect, val x: Float, val y: Float, val intensity: Float)

    private class AttackSoundSink : SoundSink {
        val calls = mutableListOf<SpatialCall>()
        override var isMuted = false
        override var isSfxEnabled = true
        override var isBgmEnabled = true
        override var sfxVolume = 1f
        override var bgmVolume = 1f

        override fun play(effect: SoundEffect) = Unit

        override fun playAt(effect: SoundEffect, worldX: Float, worldY: Float, intensity: Float) {
            calls += SpatialCall(effect, worldX, worldY, intensity)
        }
    }
}
