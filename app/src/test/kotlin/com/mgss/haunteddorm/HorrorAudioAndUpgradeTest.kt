package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.InMemoryKeyValueStore
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.BgmTrack
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.SoundCatalog
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.SoundVariantSelector
import com.mgss.haunteddorm.game.engine.SpatialAudioMixer
import com.mgss.haunteddorm.game.engine.TensionCalculator
import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.engine.UpgradeStatus
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.VisualEffectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private class RecordingSoundSink : SoundSink {
    override var isMuted: Boolean = false
    override var isSfxEnabled: Boolean = true
    override var isBgmEnabled: Boolean = true
    override var sfxVolume: Float = 1f
    override var bgmVolume: Float = 1f

    val played = mutableListOf<SoundEffect>()
    val spatialCalls = mutableListOf<Triple<SoundEffect, Float, Float>>()

    override fun play(effect: SoundEffect) {
        if (!isMuted && isSfxEnabled) {
            played.add(effect)
        }
    }

    override fun playAt(effect: SoundEffect, worldX: Float, worldY: Float, intensity: Float) {
        if (!isMuted && isSfxEnabled) {
            played.add(effect)
            spatialCalls.add(Triple(effect, worldX, worldY))
        }
    }

    fun clear() {
        played.clear()
        spatialCalls.clear()
    }
}

class HorrorAudioAndUpgradeTest {

    @Test
    fun soundCatalogCoversAll33Effects63SfxVariantsAnd3BgmTracks() {
        assertEquals(SoundEffect.entries.toSet(), SoundCatalog.specs.keys)
        assertEquals(33, SoundEffect.entries.size)

        val allResIds = mutableListOf<Int>()
        for (effect in SoundEffect.entries) {
            val spec = SoundCatalog.specFor(effect)
            assertTrue("Effect $effect must have >= 1 clip", spec.resIds.isNotEmpty())
            assertTrue("Effect $effect volume must be in (0, 1]", spec.volume > 0f && spec.volume <= 1f)
            assertTrue("Effect $effect priority must be in 1..3", spec.priority in 1..3)
            allResIds.addAll(spec.resIds)
        }
        assertEquals(63, allResIds.size)
        assertEquals("All 63 SFX resource IDs must be unique", 63, allResIds.toSet().size)

        val bgmIds = SoundCatalog.bgmResIds.values.toList() + SoundCatalog.dangerHeartbeatResId
        assertEquals(3, bgmIds.toSet().size)
        assertTrue(BgmTrack.LOBBY in SoundCatalog.bgmResIds)
        assertTrue(BgmTrack.BATTLE in SoundCatalog.bgmResIds)
        assertTrue("BGM and SFX resource IDs must not overlap", (allResIds.toSet() intersect bgmIds.toSet()).isEmpty())

        assertEquals(4, SoundCatalog.specFor(SoundEffect.FOOTSTEP).resIds.size)
        for (eff in listOf(
            SoundEffect.MATCH_START,
            SoundEffect.UPGRADE,
            SoundEffect.TURRET_FIRE,
            SoundEffect.DOOR_SCRATCH,
            SoundEffect.GHOST_ROAR,
            SoundEffect.GHOST_ATTACK
        )) {
            assertEquals("$eff should have 3 variants", 3, SoundCatalog.specFor(eff).resIds.size)
        }
        assertEquals(2, SoundCatalog.specFor(SoundEffect.GHOST_KILL_VOICE).resIds.size)
    }

    @Test
    fun variantSelectorNeverRepeatsConsecutiveVariant() {
        val rng = Random(2026)
        assertEquals(0, SoundVariantSelector.pickVariantIndex(1, 0, rng))
        for (count in listOf(2, 3, 4)) {
            var last: Int? = null
            repeat(200) {
                val picked = SoundVariantSelector.pickVariantIndex(count, last, rng)
                assertTrue(picked in 0 until count)
                if (last != null) {
                    assertNotEquals("Consecutive pick repeated for count=$count", last, picked)
                }
                last = picked
            }
        }
    }

    @Test
    fun spatialAudioMixerComputesDistanceAttenuationAndStereoPanning() {
        // 中心近距满音量
        val center = SpatialAudioMixer.compute(10f, 10f, 10f, 10f)
        assertEquals(1f, center.leftGain, 0.02f)
        assertEquals(1f, center.rightGain, 0.02f)

        // 声源在左 -> 左声道 > 右声道
        val leftSrc = SpatialAudioMixer.compute(4f, 10f, 10f, 10f)
        assertTrue("Left source should pan left: $leftSrc", leftSrc.leftGain > leftSrc.rightGain + 0.15f)

        // 声源在右 -> 右声道 > 左声道
        val rightSrc = SpatialAudioMixer.compute(16f, 10f, 10f, 10f)
        assertTrue("Right source should pan right: $rightSrc", rightSrc.rightGain > rightSrc.leftGain + 0.15f)

        // 远距无保底 -> 静默
        val farSilent = SpatialAudioMixer.compute(40f, 10f, 10f, 10f, falloff = 1.0f, minFloorGain = 0f)
        assertEquals(0f, farSilent.maxGain, 0.001f)

        // 远距带保底（如全图破门/鬼吼）-> 保留至少保底音量且带方向感
        val farFloor = SpatialAudioMixer.compute(40f, 10f, 10f, 10f, falloff = 0.75f, minFloorGain = 0.40f)
        assertTrue("Floor gain should remain audible: $farFloor", farFloor.rightGain > 0.35f)
        assertTrue("Far right sound should still pan right: $farFloor", farFloor.rightGain > farFloor.leftGain)
    }

    @Test
    fun tensionCalculatorTracksCountdownProximityAttackAndGameEnd() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(123))
        val state = engine.state
        val player = state.player()!!
        val room = state.rooms.first { it.label == "B2" }

        // 倒计时前期无心跳，临近结束渐强
        state.countdownRemaining = 20f
        assertEquals(0f, TensionCalculator.compute(state), 0.01f)
        state.countdownRemaining = 1.0f
        assertTrue(TensionCalculator.compute(state) > 0.15f)

        // 玩家在走廊暴露被追 -> 极高张力
        state.phase = GamePhase.PLAYING
        state.ghost.state = GhostState.CHASING_OUTSIDE
        assertTrue(TensionCalculator.compute(state) >= 0.90f)

        // 玩家上床锁门，猛鬼远离 -> 平静低张力
        player.x = room.bedPos.x + 0.5f
        player.y = room.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())
        state.ghost.state = GhostState.PATROLLING
        state.ghost.targetRoomId = null
        state.ghost.x = 0f
        state.ghost.y = 0f
        val calm = TensionCalculator.compute(state)

        // 猛鬼贴门攻击 + 残血门 -> 明显拉满危机
        state.ghost.state = GhostState.ATTACKING_DOOR
        state.ghost.targetRoomId = room.id
        state.ghost.x = room.door.outsidePos.x + 0.5f
        state.ghost.y = room.door.outsidePos.y + 0.5f
        room.door.hp = room.door.maxHp * 0.20f
        val critical = TensionCalculator.compute(state)
        assertTrue("Critical ($critical) should greatly exceed calm ($calm)", critical > 0.85f && critical > calm + 0.5f)

        // 胜负结束后归零
        state.phase = GamePhase.VICTORY
        assertEquals(0f, TensionCalculator.compute(state), 0.001f)
    }

    @Test
    fun metaProgressStorePersistsAudioSettingsWithClamping() {
        val store = MetaProgressStore(InMemoryKeyValueStore())
        assertTrue(store.isBgmEnabled)
        assertTrue(store.isSfxEnabled)
        assertEquals(75, store.bgmVolumePercent)
        assertEquals(90, store.sfxVolumePercent)

        store.isBgmEnabled = false
        store.isSfxEnabled = true
        store.bgmVolumePercent = 140
        store.sfxVolumePercent = -20
        assertFalse(store.isBgmEnabled)
        assertTrue(store.isSfxEnabled)
        assertEquals(100, store.bgmVolumePercent)
        assertEquals(0, store.sfxVolumePercent)
    }

    @Test
    fun gameEngineEmitsAllSpecializedHorrorSoundsAndUpgradeVisualFeedback() {
        val sink = RecordingSoundSink()
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), soundSink = sink, random = Random(42))

        // 1. 开局音效
        assertTrue(SoundEffect.MATCH_START in sink.played)
        sink.clear()

        // 玩家走动产生脚步声
        engine.setJoystick(1f, 0f)
        repeat(15) { engine.step(0.05f) }
        assertTrue("Walking should emit FOOTSTEP", SoundEffect.FOOTSTEP in sink.played)
        engine.setJoystick(0f, 0f)
        sink.clear()

        // 让全体 AI 入睡，玩家进入 B2 并上床
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val player = engine.state.player()!!
        player.x = roomB2.bedPos.x + 0.5f
        player.y = roomB2.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())
        assertTrue(SoundEffect.BED_SLEEP in sink.played)

        for (idx in 1 until engine.state.survivors.size) {
            val s = engine.state.survivors[idx]
            val r = engine.state.rooms[idx + 6]
            r.ownerSurvivorId = s.id
            r.door.isClosed = true
            s.roomId = r.id
            s.isSleeping = true
            s.x = r.bedPos.x + 0.5f
            s.y = r.bedPos.y + 0.5f
        }

        // 2. 倒计时最后 3 秒滴答 + 午夜鬼入场咆哮
        sink.clear()
        engine.state.countdownRemaining = 3.05f
        repeat(70) {
            engine.step(0.05f)
            if (engine.state.phase == GamePhase.PLAYING) return@repeat
        }
        assertEquals(GamePhase.PLAYING, engine.state.phase)
        assertEquals(3, sink.played.count { it == SoundEffect.COUNTDOWN_TICK })
        assertTrue(SoundEffect.GHOST_ROAR in sink.played)

        // 3. 建造、出售、升级及升级反馈
        sink.clear()
        player.coins = 500_000.0
        player.energy = 100_000.0
        val tiles = roomB2.buildableTiles()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, tiles[0]))
        assertTrue(SoundEffect.BUILD in sink.played)

        assertTrue(engine.trySellBuilding(roomB2.id, tiles[0]))
        assertTrue(SoundEffect.COIN in sink.played)

        sink.clear()
        engine.state.effects.clear()
        engine.state.floatingTexts.clear()
        engine.state.alerts.clear()

        assertTrue(engine.tryUpgradeDoor(roomB2.id))
        assertTrue(SoundEffect.UPGRADE in sink.played)
        assertTrue(engine.state.effects.any { it.type == VisualEffectType.LEVEL_UP_RING })
        assertTrue(engine.state.floatingTexts.any { it.text.contains("升级!") })
        assertTrue(engine.state.alerts.any { it.message.contains("已升至 Lv.2") })

        sink.clear()
        while (roomB2.door.level < 12) {
            assertTrue(engine.tryUpgradeDoor(roomB2.id))
        }
        assertTrue(SoundEffect.UPGRADE_MAX in sink.played)

        sink.clear()
        assertTrue(engine.tryUpgradeBed(roomB2.id))
        assertTrue(SoundEffect.UPGRADE in sink.played)
        while (roomB2.bedLevel < 12) {
            assertTrue(engine.tryUpgradeBed(roomB2.id))
        }
        assertTrue(SoundEffect.UPGRADE_MAX in sink.played)

        // 4. 应急维修 + 全套专属武器/黑科技音效（普通炮/重炮/寒冰炮/电磁线圈/圣水/能量罩/地雷/断头台/狂暴）
        sink.clear()
        assertTrue(engine.tryUseEmergencyRepair(roomB2.id))
        assertTrue(SoundEffect.REPAIR in sink.played)

        assertTrue(engine.tryBuild(roomB2.id, BuildingType.GAME_CONSOLE, tiles[0]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, tiles[1])) // Lv.1 普通炮
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, tiles[2]))
        roomB2.buildingAt(tiles[2])!!.level = 6 // Lv.6 高阶重炮
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.FROST_TURRET, tiles[3]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TESLA_COIL, tiles[4]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.HOLY_WATER, tiles[5]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.ENERGY_SHIELD, tiles[6]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.BARBED_MINE, tiles[7]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.GUILLOTINE, tiles[8]))

        val g = engine.state.ghost
        g.level = 5
        g.maxLevelReached = 5
        g.maxHp = 50000f
        g.hp = 50000f // 满血确保先贴门进攻而不直接残血撤退
        g.atk = 10f
        g.state = GhostState.MOVING_TO_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        g.attackDurationOnCurrentDoor = 4.0f
        g.rageCooldown = 0f
        roomB2.emergencyRepairRemaining = 0f
        roomB2.door.hp = roomB2.door.maxHp * 0.04f // 圣水回+25%后为29% (<30%触发能量罩)

        sink.clear()
        repeat(25) { engine.step(0.05f) }
        assertTrue("Expected ALARM", SoundEffect.ALARM in sink.played)
        assertTrue("Expected DOOR_SCRATCH", SoundEffect.DOOR_SCRATCH in sink.played)
        assertTrue("Expected TURRET_FIRE", SoundEffect.TURRET_FIRE in sink.played)
        assertTrue("Expected TURRET_HEAVY_FIRE", SoundEffect.TURRET_HEAVY_FIRE in sink.played)
        assertTrue("Expected FROST_FIRE", SoundEffect.FROST_FIRE in sink.played)
        assertTrue("Expected TESLA_ARC", SoundEffect.TESLA_ARC in sink.played)
        assertTrue("Expected HOLY_HEAL", SoundEffect.HOLY_HEAL in sink.played)
        assertTrue("Expected SHIELD_ACTIVATE", SoundEffect.SHIELD_ACTIVATE in sink.played)
        assertTrue("Expected GHOST_RAGE or GHOST_SHOCK", SoundEffect.GHOST_RAGE in sink.played || SoundEffect.GHOST_SHOCK in sink.played)

        // 4b. 低门血触发震撼地雷 + 符咒弹射器打断技能
        roomB2.door.shieldTimer = 0f
        roomB2.door.hp = roomB2.door.maxHp * 0.10f
        g.atkTimer = 0.01f
        sink.clear()
        repeat(5) { engine.step(0.05f) }
        assertTrue("Expected MINE_BLAST", SoundEffect.MINE_BLAST in sink.played)

        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TALISMAN_LAUNCHER, tiles[10]))
        g.stunTimer = 0f
        g.rageTimer = 0f
        g.rageCooldown = 0f
        g.shockCooldown = 0f
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomB2.id
        g.attackDurationOnCurrentDoor = 10f
        sink.clear()
        repeat(5) { engine.step(0.05f) }
        assertTrue("Expected TALISMAN_CHARM", SoundEffect.TALISMAN_CHARM in sink.played)

        // 4c. 残血触发断头台斩杀 + 撤退低呜 + 诱捕器定身
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TRAP_NET, tiles[9]))
        g.hp = 8000f // < 20% 触发断头台与残血撤退
        g.stunTimer = 0f
        g.rootTimer = 0f
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        sink.clear()
        repeat(10) { engine.step(0.05f) }
        assertTrue("Expected GUILLOTINE_SLASH", SoundEffect.GUILLOTINE_SLASH in sink.played)
        assertTrue("Expected GHOST_RETREAT", SoundEffect.GHOST_RETREAT in sink.played)
        assertTrue("Expected TRAP_NET", SoundEffect.TRAP_NET in sink.played)

        // 5. 破门、淘汰与失败音效
        sink.clear()
        roomB2.buildings.clear()
        roomB2.emergencyRepairRemaining = 0f
        roomB2.door.shieldTimer = 0f
        roomB2.door.hp = 1f
        g.hp = 50000f
        g.stunTimer = 0f
        g.rootTimer = 0f
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        g.atkTimer = 0.01f
        repeat(80) {
            engine.step(0.05f)
            if (engine.state.phase == GamePhase.DEFEAT) return@repeat
        }
        assertTrue(SoundEffect.DOOR_BREAK in sink.played)
        assertTrue(SoundEffect.SURVIVOR_ELIMINATED in sink.played)
        assertEquals(GamePhase.DEFEAT, engine.state.phase)
        assertTrue(SoundEffect.DEFEAT in sink.played)
    }

    @Test
    fun victorySoundPlaysOnGhostDefeated() {
        val sink = RecordingSoundSink()
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), soundSink = sink, random = Random(7))
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val player = engine.state.player()!!
        roomB2.ownerSurvivorId = player.id
        roomB2.door.isClosed = true
        player.roomId = roomB2.id
        player.isSleeping = true
        player.coins = 5000.0
        player.energy = 1000.0
        val tile = roomB2.buildableTiles().first()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TESLA_COIL, tile))

        sink.clear()
        engine.state.phase = GamePhase.PLAYING
        engine.state.ghost.state = GhostState.ATTACKING_DOOR
        engine.state.ghost.targetRoomId = roomB2.id
        engine.state.ghost.x = roomB2.door.outsidePos.x + 0.5f
        engine.state.ghost.y = roomB2.door.outsidePos.y + 0.5f
        engine.state.ghost.hp = 10f

        engine.step(0.05f)
        assertEquals(GamePhase.VICTORY, engine.state.phase)
        assertTrue(SoundEffect.VICTORY in sink.played)
    }

    @Test
    fun upgradeAdvisorChecksAllEligibilityAndAutoCloseConditions() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(99))
        val room = engine.state.rooms.first { it.label == "B2" }
        val player = engine.state.player()!!
        player.x = room.bedPos.x + 0.5f
        player.y = room.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())

        player.coins = 10.0
        player.energy = 0.0
        val bedNoCoin = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertTrue(bedNoCoin is UpgradeStatus.InsufficientResources)
        assertEquals(15, (bedNoCoin as UpgradeStatus.InsufficientResources).missingCoins)
        assertEquals("金币不足", bedNoCoin.shortCloseTag())
        assertTrue(bedNoCoin.reasonText().contains("15 金币"))

        player.coins = 25.0
        assertTrue(UpgradeAdvisor.checkBed(room, player.coins, player.energy).canUpgrade)
        assertTrue(engine.tryUpgradeBed(room.id))
        val afterBedLv2 = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertFalse("Bed Lv3 requires Door Lv2, should trigger auto-close", afterBedLv2.canUpgrade)
        assertTrue(afterBedLv2 is UpgradeStatus.RequiresDoor)
        assertEquals("需门 Lv.2", afterBedLv2.shortCloseTag())

        room.door.level = 3
        player.coins = 200.0
        assertTrue(engine.tryUpgradeBed(room.id))
        val afterBedLv3 = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertTrue(afterBedLv3.canUpgrade)

        val tiles = room.buildableTiles()
        assertTrue(engine.tryBuild(room.id, BuildingType.TURRET, tiles[0]))
        val turret = room.buildingAt(tiles[0])!!
        turret.level = 4
        player.coins = 1000.0
        val turretReqConsole = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertTrue(turretReqConsole is UpgradeStatus.RequiresConsole)
        assertEquals("需游戏机 Lv.1", turretReqConsole.shortCloseTag())

        assertTrue(engine.tryBuild(room.id, BuildingType.GAME_CONSOLE, tiles[1]))
        turret.level = 5
        player.coins = 600.0
        player.energy = 6.0
        val turretNoEnergy = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertEquals(UpgradeStatus.InsufficientResources(0, 10), turretNoEnergy)
        assertEquals("电力不足", turretNoEnergy.shortCloseTag())

        player.coins = 100.0
        val turretBothShort = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertEquals(UpgradeStatus.InsufficientResources(412, 10), turretBothShort)
        assertEquals("金币与电力不足", turretBothShort.shortCloseTag())

        room.bedLevel = 12
        assertEquals(UpgradeStatus.MaxLevel, UpgradeAdvisor.checkBed(room, 999999.0, 999999.0))
        assertEquals("已满级", UpgradeAdvisor.checkBed(room, 999999.0, 999999.0).shortCloseTag())

        room.door.isBroken = true
        assertEquals(UpgradeStatus.DoorBroken, UpgradeAdvisor.checkDoor(room, 999999.0, 999999.0))
        assertEquals("房门已破损", UpgradeAdvisor.checkDoor(room, 999999.0, 999999.0).shortCloseTag())

        room.door.isBroken = false
        room.door.level = 1
        room.bedLevel = 1
        turret.level = 1
        assertTrue(engine.tryBuild(room.id, BuildingType.TURRET, tiles[2]))
        player.coins = 500.0
        player.energy = 0.0
        val summary = UpgradeAdvisor.summarizeRoomUpgradeable(room, player.coins, player.energy)
        assertTrue("Expected 床 in $summary", "床" in summary)
        assertTrue("Expected 宿舍门 in $summary", "宿舍门" in summary)
        assertTrue("Expected 炮台×2 in $summary", "炮台×2" in summary)
        assertTrue("Expected 游戏机 in $summary", "游戏机" in summary)
    }
}
