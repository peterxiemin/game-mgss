package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.SoundCatalog
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.SoundVariantSelector
import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.engine.UpgradeStatus
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.VisualEffectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private class RecordingSoundSink : SoundSink {
    override var isMuted: Boolean = false
    val played = mutableListOf<SoundEffect>()

    override fun play(effect: SoundEffect) {
        if (!isMuted) {
            played.add(effect)
        }
    }

    fun clear() = played.clear()
}

class HorrorAudioAndUpgradeTest {

    @Test
    fun soundCatalogCoversAll18EffectsAnd36DistinctVariants() {
        assertEquals(SoundEffect.entries.toSet(), SoundCatalog.specs.keys)

        val allResIds = mutableListOf<Int>()
        for (effect in SoundEffect.entries) {
            val spec = SoundCatalog.specFor(effect)
            assertTrue("Effect $effect must have >= 1 clip", spec.resIds.isNotEmpty())
            assertTrue("Effect $effect volume must be in (0, 1]", spec.volume > 0f && spec.volume <= 1f)
            allResIds.addAll(spec.resIds)
        }
        assertEquals(36, allResIds.size)
        assertEquals("All 36 WAV resource IDs must be unique", 36, allResIds.toSet().size)

        val threeVariantStages = listOf(
            SoundEffect.MATCH_START,
            SoundEffect.UPGRADE,
            SoundEffect.TURRET_FIRE,
            SoundEffect.TECH_ATTACK,
            SoundEffect.DOOR_SCRATCH,
            SoundEffect.GHOST_ROAR
        )
        for (eff in threeVariantStages) {
            assertEquals("$eff should have 3 horror variants", 3, SoundCatalog.specFor(eff).resIds.size)
        }

        val twoVariantStages = listOf(
            SoundEffect.BED_SLEEP,
            SoundEffect.BUILD,
            SoundEffect.DOOR_BREAK,
            SoundEffect.GHOST_SKILL,
            SoundEffect.ALARM,
            SoundEffect.SURVIVOR_ELIMINATED
        )
        for (eff in twoVariantStages) {
            assertEquals("$eff should have 2 horror variants", 2, SoundCatalog.specFor(eff).resIds.size)
        }
    }

    @Test
    fun variantSelectorNeverRepeatsConsecutiveVariant() {
        val rng = Random(2026)
        assertEquals(0, SoundVariantSelector.pickVariantIndex(1, 0, rng))
        for (count in listOf(2, 3)) {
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
    fun gameEngineEmitsAllStageHorrorSoundsAndUpgradeVisualFeedback() {
        val sink = RecordingSoundSink()
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), soundSink = sink, random = Random(42))

        // 1. 开局音效
        assertTrue(SoundEffect.MATCH_START in sink.played)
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

        // 3. 建造、出售、升级及升级反馈（光环、跳字、提示条、UPGRADE / UPGRADE_MAX）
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

        // 升门到满级 Lv.12 触发 UPGRADE_MAX
        sink.clear()
        while (roomB2.door.level < 12) {
            assertTrue(engine.tryUpgradeDoor(roomB2.id))
        }
        assertTrue(SoundEffect.UPGRADE_MAX in sink.played)

        // 升床到 Lv.2（可继续升级）与 Lv.12（满级）
        sink.clear()
        assertTrue(engine.tryUpgradeBed(roomB2.id))
        assertTrue(SoundEffect.UPGRADE in sink.played)
        while (roomB2.bedLevel < 12) {
            assertTrue(engine.tryUpgradeBed(roomB2.id))
        }
        assertTrue(SoundEffect.UPGRADE_MAX in sink.played)

        // 建造矿机并升至满级 Lv.4
        sink.clear()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.COPPER_MINE, tiles[0]))
        while (roomB2.buildingAt(tiles[0])!!.level < 4) {
            assertTrue(engine.tryUpgradeBuilding(roomB2.id, tiles[0]))
        }
        assertTrue(SoundEffect.UPGRADE in sink.played)
        assertTrue(SoundEffect.UPGRADE_MAX in sink.played)

        // 4. 应急维修 + 炮台/黑科技攻击 + 猛鬼警报/挠门/技能/破门/淘汰
        sink.clear()
        assertTrue(engine.tryUseEmergencyRepair(roomB2.id))
        assertTrue(SoundEffect.REPAIR in sink.played)

        // 建造炮台、电磁线圈、断头台，让猛鬼来到 B2 门口触发警报、挠门、炮台/科技攻击、狂暴技能
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, tiles[1]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TESLA_COIL, tiles[2]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.GUILLOTINE, tiles[3]))

        val g = engine.state.ghost
        g.level = 5
        g.maxLevelReached = 5
        g.maxHp = 50000f
        g.hp = 50000f
        g.atk = 10f
        g.state = GhostState.MOVING_TO_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        g.attackDurationOnCurrentDoor = 4.0f
        g.rageCooldown = 0f

        sink.clear()
        repeat(25) { engine.step(0.05f) }
        assertTrue(SoundEffect.ALARM in sink.played)
        assertTrue(SoundEffect.DOOR_SCRATCH in sink.played)
        assertTrue(SoundEffect.TURRET_FIRE in sink.played)
        assertTrue(SoundEffect.TECH_ATTACK in sink.played)
        assertTrue(SoundEffect.GHOST_SKILL in sink.played)

        // 破门与淘汰 + 失败音效
        sink.clear()
        roomB2.buildings.clear()
        roomB2.emergencyRepairRemaining = 0f
        roomB2.door.hp = 1f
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

        // 1. 钱不够升床 (Lv1->Lv2 需 25 金币)
        player.coins = 10.0
        player.energy = 0.0
        val bedNoCoin = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertTrue(bedNoCoin is UpgradeStatus.InsufficientResources)
        assertEquals(15, (bedNoCoin as UpgradeStatus.InsufficientResources).missingCoins)
        assertEquals("金币不足", bedNoCoin.shortCloseTag())
        assertTrue(bedNoCoin.reasonText().contains("15 金币"))

        // 2. 升完床 Lv1->Lv2 后若刚好余额不足升 Lv3，或受门等级限制 -> !after.canUpgrade（自动关闭触发条件）
        player.coins = 25.0
        assertTrue(UpgradeAdvisor.checkBed(room, player.coins, player.energy).canUpgrade)
        assertTrue(engine.tryUpgradeBed(room.id))
        val afterBedLv2 = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertFalse("Bed Lv3 requires Door Lv2, should trigger auto-close", afterBedLv2.canUpgrade)
        assertTrue(afterBedLv2 is UpgradeStatus.RequiresDoor)
        assertEquals("需门 Lv.2", afterBedLv2.shortCloseTag())

        // 3. 若钱足够且门满足前置，则升级完仍可继续升级 -> 不应自动关闭
        room.door.level = 3
        player.coins = 200.0
        assertTrue(engine.tryUpgradeBed(room.id)) // -> Lv3 (50g), rem 150g >= 100g (Lv4)
        val afterBedLv3 = UpgradeAdvisor.checkBed(room, player.coins, player.energy)
        assertTrue(afterBedLv3.canUpgrade)

        // 4. 炮台 Lv4->Lv5 需游戏机 Lv1 前置
        val tiles = room.buildableTiles()
        assertTrue(engine.tryBuild(room.id, BuildingType.TURRET, tiles[0]))
        val turret = room.buildingAt(tiles[0])!!
        turret.level = 4
        player.coins = 1000.0
        val turretReqConsole = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertTrue(turretReqConsole is UpgradeStatus.RequiresConsole)
        assertEquals("需游戏机 Lv.1", turretReqConsole.shortCloseTag())

        // 5. 电力不足与双资源不足文案
        assertTrue(engine.tryBuild(room.id, BuildingType.GAME_CONSOLE, tiles[1]))
        turret.level = 5 // Lv6 需 512 金币 + 16 电力
        player.coins = 600.0
        player.energy = 6.0
        val turretNoEnergy = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertEquals(UpgradeStatus.InsufficientResources(0, 10), turretNoEnergy)
        assertEquals("电力不足", turretNoEnergy.shortCloseTag())

        player.coins = 100.0
        val turretBothShort = UpgradeAdvisor.checkBuilding(room, turret, player.coins, player.energy)
        assertEquals(UpgradeStatus.InsufficientResources(412, 10), turretBothShort)
        assertEquals("金币与电力不足", turretBothShort.shortCloseTag())

        // 6. 满级与门破损
        room.bedLevel = 12
        assertEquals(UpgradeStatus.MaxLevel, UpgradeAdvisor.checkBed(room, 999999.0, 999999.0))
        assertEquals("已满级", UpgradeAdvisor.checkBed(room, 999999.0, 999999.0).shortCloseTag())

        room.door.isBroken = true
        assertEquals(UpgradeStatus.DoorBroken, UpgradeAdvisor.checkDoor(room, 999999.0, 999999.0))
        assertEquals("房门已破损", UpgradeAdvisor.checkDoor(room, 999999.0, 999999.0).shortCloseTag())

        // 7. 房间可升级摘要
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
