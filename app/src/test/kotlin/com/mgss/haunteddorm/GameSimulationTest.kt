package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.DormMapTemplates
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.config.HoneyBadgerUpgradeType
import com.mgss.haunteddorm.game.config.InMemoryKeyValueStore
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.damageGhost
import com.mgss.haunteddorm.game.engine.GridPathfinder
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.RoomShapeType
import com.mgss.haunteddorm.ui.CameraController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameSimulationTest {

    @Test
    fun stalledSiegeSwitchesRoomsButKeepsPressuringWeakDoors() {
        for (strategy in listOf("classic_ghost", "weakest_hunter")) {
            val config = MatchConfig(isSpectatorMode = true, ghostStrategyId = strategy)
            val engine = GameEngine(config, random = Random(42))
            val ghost = engine.state.ghost
            for (step in 1..1200) {
                engine.step(0.05f)
                if (ghost.state == GhostState.ATTACKING_DOOR) break
            }
            val room = requireNotNull(engine.state.roomById(ghost.targetRoomId))
            assertTrue(ghost.siegeLimitSeconds in 12f..18f)
            ghost.attackDurationOnCurrentDoor = 19f
            ghost.atkTimer = 1f
            room.door.hp = room.door.maxHp * 0.2f
            engine.step(0.05f)
            assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
            room.door.hp = room.door.maxHp
            engine.step(0.05f)
            assertEquals(GhostState.PATROLLING, ghost.state)
            engine.step(0.05f)
            assertEquals(GhostState.MOVING_TO_DOOR, ghost.state)
            assertTrue(room.id != ghost.targetRoomId)
        }
    }

    @Test
    fun firstSiegeVariesAcrossMatches() {
        val targets = (0 until 120).map { seed ->
            val engine = GameEngine(MatchConfig(isSpectatorMode = true), random = Random(seed))
            val ghost = engine.state.ghost
            for (step in 1..1200) {
                engine.step(0.05f)
                if (ghost.state == GhostState.ATTACKING_DOOR) break
            }
            assertEquals(GhostState.ATTACKING_DOOR, ghost.state)
            requireNotNull(ghost.targetRoomId)
        }
        val counts = targets.groupingBy { it }.eachCount()
        println("First siege distribution: $counts")
        assertTrue(counts.size >= 5)
        assertTrue(counts.values.max() < targets.size / 2)
    }


    // =========================================================================
    // AC-1: 16 间异形宿舍地图连通性与数值表完整性
    // =========================================================================
    @Test
    fun ac1_mapHas16IrregularRoomsAndFullBfsConnectivity() {
        val built = DormMapTemplates.createClassic16RoomMap()
        val errors = DormMapTemplates.validateMapIntegrity(built)
        assertTrue("Map integrity errors: $errors", errors.isEmpty())
        assertEquals(16, built.rooms.size)

        val shapes = built.rooms.map { it.shapeType }.toSet()
        assertTrue("Expected >=5 shape families, got $shapes", shapes.size >= 5)
        assertTrue(RoomShapeType.U_CONCAVE in shapes)
        assertTrue(RoomShapeType.L_SHAPE in shapes)
        assertTrue(RoomShapeType.T_SHAPE in shapes)
        assertTrue(RoomShapeType.NARROW_STRIP in shapes)

        val engine = GameEngine(MatchConfig(isSpectatorMode = true))
        for (room in engine.state.rooms) {
            val path = GridPathfinder.findPath(engine.state, engine.state.ghostSpawnPos, room.door.outsidePos)
            assertTrue("Ghost cannot reach room ${room.label} door ${room.door.outsidePos}", path.isNotEmpty())
        }
    }

    @Test
    fun ac1_balanceTablesAreStrictlyMonotonicAndValid() {
        for (i in 1 until GameBalanceConfig.BED_LEVELS.size) {
            val prev = GameBalanceConfig.BED_LEVELS[i - 1]
            val cur = GameBalanceConfig.BED_LEVELS[i]
            assertTrue(cur.coinPerSec > prev.coinPerSec)
            assertTrue(cur.coinCost > prev.coinCost)
            assertTrue(cur.requiredDoorLevel <= 12)
        }
        for (i in 1 until GameBalanceConfig.DOOR_LEVELS.size) {
            assertTrue(GameBalanceConfig.DOOR_LEVELS[i].maxHp > GameBalanceConfig.DOOR_LEVELS[i - 1].maxHp)
            assertTrue(GameBalanceConfig.DOOR_LEVELS[i].coinCost > GameBalanceConfig.DOOR_LEVELS[i - 1].coinCost)
        }
        for (i in 1 until GameBalanceConfig.TURRET_LEVELS.size) {
            assertTrue(GameBalanceConfig.TURRET_LEVELS[i].damage > GameBalanceConfig.TURRET_LEVELS[i - 1].damage)
        }
        for (i in 1 until GameBalanceConfig.GHOST_LEVELS.size) {
            assertTrue(GameBalanceConfig.GHOST_LEVELS[i].maxHp > GameBalanceConfig.GHOST_LEVELS[i - 1].maxHp)
            assertTrue(GameBalanceConfig.GHOST_LEVELS[i].atk > GameBalanceConfig.GHOST_LEVELS[i - 1].atk)
        }
    }

    // =========================================================================
    // AC-2: 倒计时选房、玩家入睡快进、未上床超时猛鬼追击
    // =========================================================================
    @Test
    fun ac2_playerAndAiRoomSelectionAndFastForwardCountdown() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(42))
        val targetRoom = engine.state.rooms.first { it.label == "B2" }
        assertTrue(engine.setPlayerWalkTarget(targetRoom.bedPos))

        // 模拟前 12 秒寻路移动
        repeat(240) {
            engine.step(0.05f)
            if (engine.getPlayerCurrentEmptyRoom() != null) {
                engine.enterBedInCurrentRoom()
            }
        }

        val player = engine.state.player()!!
        assertTrue("Player should be sleeping after walking into room", player.isSleeping)
        assertNotNull(player.roomId)
        assertTrue("All 6 survivors should sleep", engine.state.survivors.all { it.isSleeping })
        assertTrue("Countdown should fast-forward to <=3s and transition to PLAYING", engine.state.phase == GamePhase.PLAYING)
    }

    @Test
    fun ac2_unbeddedPlayerGetsChasedAndEliminatedAfterCountdown() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(7))
        // 玩家站走廊原地不动，AI 舍友正常找房
        repeat(700) {
            engine.step(0.05f)
            if (engine.state.phase == GamePhase.DEFEAT) return@repeat
        }
        assertEquals(GamePhase.DEFEAT, engine.state.phase)
        assertFalse(engine.state.player()!!.isAlive)
    }

    // =========================================================================
    // AC-3: 双轨经济、前置校验、门回满血、跨房火力、9 种黑科技与出售返还
    // =========================================================================
    @Test
    fun ac3_economyDoorPrerequisitesCrossfireAndAllBlackTech() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(11))
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val roomC2 = engine.state.rooms.first { it.label == "C2" }
        val player = engine.state.player()!!
        val ai = engine.state.survivors[1]

        // 让玩家占据 B2，AI 占据对门 C2
        player.x = roomB2.bedPos.x + 0.5f
        player.y = roomB2.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())

        roomC2.ownerSurvivorId = ai.id
        roomC2.door.isClosed = true
        ai.roomId = roomC2.id
        ai.isSleeping = true
        ai.x = roomC2.bedPos.x + 0.5f
        ai.y = roomC2.bedPos.y + 0.5f

        // 让其余 4 名测试舍友也处于已入睡状态，避免在走廊吸引猛鬼离开 B2 门口
        for (idx in 2 until engine.state.survivors.size) {
            val s = engine.state.survivors[idx]
            val r = engine.state.rooms[idx + 6]
            r.ownerSurvivorId = s.id
            r.door.isClosed = true
            s.roomId = r.id
            s.isSleeping = true
            s.x = r.bedPos.x + 0.5f
            s.y = r.bedPos.y + 0.5f
        }

        // 资源不足拒绝扣费
        player.coins = 5.0
        assertFalse(engine.tryUpgradeBed(roomB2.id))
        assertEquals(5.0, player.coins, 0.01)

        // 升床前置校验：Lv2->Lv3 需要 Door Lv2
        player.coins = 100.0
        assertTrue(engine.tryUpgradeBed(roomB2.id)) // -> Lv2 (25g)
        assertFalse("Bed Lv3 must require Door Lv2", engine.tryUpgradeBed(roomB2.id))

        // 门受伤后升级应回满血
        roomB2.door.hp = 10f
        assertTrue(engine.tryUpgradeDoor(roomB2.id)) // -> Lv2 (16g)
        assertEquals(roomB2.door.maxHp, roomB2.door.hp, 0.01f)
        assertTrue(engine.tryUpgradeBed(roomB2.id)) // -> Lv3

        // 建造游戏机、矿机、维修台与炮台；验证出售返还 50%
        player.coins = 50000.0
        player.energy = 5000.0
        val bTiles = roomB2.buildableTiles()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.GAME_CONSOLE, bTiles[0]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.COPPER_MINE, bTiles[1]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.REPAIR_STATION, bTiles[2]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, bTiles[3]))

        val coinsBeforeSell = player.coins
        assertTrue(engine.trySellBuilding(roomB2.id, bTiles[3]))
        assertEquals(coinsBeforeSell + 4.0, player.coins, 0.01) // 8g * 50% = 4g

        // 在 C2 放一座炮台 + 瞭望台 + 取款机（验证瞭望台 +30% 射程加成、ATM 偷金与跨房交叉火力协同打击 B2 门口猛鬼）
        val c2Tile = GridPos(16, 10)
        val c2WatchTile = GridPos(16, 12)
        ai.coins = 500.0
        ai.energy = 200.0
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.TURRET, c2Tile))
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.WATCH_TOWER, c2WatchTile))
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.ATM, roomC2.buildableTiles().first()))

        // 在 B2 铺上 9 种黑科技（确保各自唯一限制 & 效果）
        val remainingTiles = roomB2.buildableTiles()
        BuildingType.BUILDABLE_TECH.forEachIndexed { idx, tech ->
            assertTrue("Should build $tech", engine.tryBuild(roomB2.id, tech, remainingTiles[idx]))
            assertFalse("Duplicate $tech must fail", engine.tryBuild(roomB2.id, tech, remainingTiles.last()))
        }

        // 将猛鬼定位到 B2 门外（先测试满血攻门 -> 跨房炮台伤害、能量罩；再测试残血断头台）
        engine.state.phase = GamePhase.PLAYING
        engine.state.ghost.state = GhostState.ATTACKING_DOOR
        engine.state.ghost.targetRoomId = roomB2.id
        engine.state.ghost.x = roomB2.door.outsidePos.x + 0.5f
        engine.state.ghost.y = roomB2.door.outsidePos.y + 0.5f
        val c2DmgBefore = ai.totalDamageDealt

        // 门残血 <30%，高血量鬼 -> 猛鬼攻门触发能量罩、ATM 偷金、冰箱减速、倒刺反伤、粒子加速器与跨房炮台集火
        ai.coins = 0.0
        val aiEarnedBefore = ai.totalGoldEarned
        roomB2.door.hp = roomB2.door.maxHp * 0.04f
        engine.state.ghost.maxHp = 4000f
        engine.state.ghost.hp = 4000f
        engine.state.ghost.atkTimer = 0.01f

        // 首步 0.05s 即刻校验倒刺反伤与冰箱减速（此时 C2 炮弹尚未飞抵）
        engine.step(0.05f)
        assertTrue("Thorns should immediately reflect damage on first step", engine.state.ghost.hp < engine.state.ghost.maxHp)
        assertTrue(
            "Fridge should multiply ghost atkInterval by 1.333x (>1.25x)",
            engine.state.ghost.atkTimer > engine.state.ghost.atkInterval * 1.25f
        )

        repeat(39) { engine.step(0.05f) } // 累计 2.0s
        assertTrue("Crossfire neighbor C2 turret should damage ghost", ai.totalDamageDealt > c2DmgBefore)
        assertTrue(
            "Door shield should activate below 30% HP",
            roomB2.door.shieldTimer > 0f || roomB2.buildings.first { it.type == BuildingType.ENERGY_SHIELD }.cooldownTimer > 0f
        )
        // C2 床仅 Lv1（2s 产 4 金），totalGoldEarned 增加 >= 5.0 证明 C2 的 ATM 炮台偷金生效
        assertTrue(
            "C2 ATM should steal extra gold beyond Lv1 bed income (4g in 2s); before=$aiEarnedBefore after=${ai.totalGoldEarned}",
            ai.totalGoldEarned >= aiEarnedBefore + 5.0
        )

        // 验证粒子加速器缩短 B2 炮台冷却在 (0.50f, 0.65f] 区间（确保真实开火且受 1.40x 加速）
        val b2TurretPos = roomB2.buildableTiles().firstOrNull()
        if (b2TurretPos != null) {
            player.coins += 50.0
            assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, b2TurretPos))
            engine.step(0.05f)
            val b2Turret = roomB2.buildingAt(b2TurretPos)!!
            assertTrue(
                "Particle accelerator should set fired turret cooldown in (0.50f, 0.65f], got ${b2Turret.cooldownTimer}",
                b2Turret.cooldownTimer > 0.50f && b2Turret.cooldownTimer <= 0.65f
            )
        }

        // 再验证断头台：鬼血量 <20% 时立即斩杀 10% maxHp
        val hpBeforeGuillotine = engine.state.ghost.maxHp * 0.18f
        engine.state.ghost.hp = hpBeforeGuillotine
        engine.state.ghost.state = GhostState.ATTACKING_DOOR
        engine.step(0.05f)
        assertTrue(
            "Guillotine should drop ghost HP below 18%",
            engine.state.ghost.hp < hpBeforeGuillotine || engine.state.phase == GamePhase.VICTORY
        )
    }

    // =========================================================================
    // AC-4: 猛鬼成长、技能、符咒打断、诱捕撤退回血、破门淘汰与 240s 无头推演
    // =========================================================================
    @Test
    fun ac4_full240SecondHeadlessAiSimulationNoExceptionsOrNaN() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = true), random = Random(99))
        repeat(4800) { // 240s * 20 steps/s
            engine.step(0.05f)
            assertFalse(engine.state.ghost.x.isNaN())
            assertFalse(engine.state.ghost.y.isNaN())
            assertFalse(engine.state.ghost.hp.isNaN())
        }
        val maxGold = engine.state.survivors.maxOf { it.totalGoldEarned }
        assertTrue(
            "Ghost must reach at least Lv.3 in 240s simulation; maxLv=${engine.state.ghost.maxLevelReached}, elapsed=${engine.state.elapsedSeconds}",
            engine.state.ghost.maxLevelReached >= 3
        )
        assertTrue(
            "Match must last > 45s (no 25s Lv.1 insta-kill); elapsed=${engine.state.elapsedSeconds}, phase=${engine.state.phase}",
            engine.state.elapsedSeconds > 45f
        )
        assertTrue(
            "Expected AI survivors to earn coins; maxGold=$maxGold, phase=${engine.state.phase}, elapsed=${engine.state.elapsedSeconds}",
            maxGold > 20.0
        )
    }

    @Test
    fun ac4_talismanCancelsRageTrapNetRootsRetreatAndDoorBreakEliminates() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(123))
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val roomC2 = engine.state.rooms.first { it.label == "C2" }
        val player = engine.state.player()!!
        val victim = engine.state.survivors[1]

        // 先让其余舍友上床（player 暂留走廊验证 CHASING_OUTSIDE -> 入睡后恢复巡逻）
        roomC2.ownerSurvivorId = victim.id
        roomC2.door.isClosed = true
        victim.roomId = roomC2.id
        victim.isSleeping = true
        victim.x = roomC2.bedPos.x + 0.5f
        victim.y = roomC2.bedPos.y + 0.5f
        for (idx in 2 until engine.state.survivors.size) {
            val s = engine.state.survivors[idx]
            val r = engine.state.rooms[idx + 6]
            r.ownerSurvivorId = s.id
            r.door.isClosed = true
            s.roomId = r.id
            s.isSleeping = true
            s.x = r.bedPos.x + 0.5f
            s.y = r.bedPos.y + 0.5f
        }

        // 1. 验证 CHASING_OUTSIDE 期间玩家入睡后猛鬼正常退出 CHASING_OUTSIDE
        engine.state.phase = GamePhase.PLAYING
        engine.state.ghost.state = GhostState.PATROLLING
        engine.step(0.05f)
        assertEquals(GhostState.CHASING_OUTSIDE, engine.state.ghost.state)

        player.x = roomB2.bedPos.x + 0.5f
        player.y = roomB2.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())
        repeat(5) { engine.step(0.05f) }
        assertTrue(
            "Ghost must exit CHASING_OUTSIDE once player sleeps, got ${engine.state.ghost.state}",
            engine.state.ghost.state == GhostState.MOVING_TO_DOOR ||
                engine.state.ghost.state == GhostState.ATTACKING_DOOR ||
                engine.state.ghost.state == GhostState.PATROLLING
        )

        // 2. C2 建造符咒弹射器与诱捕器，猛鬼 Lv.3 攻门触发狂暴 -> 验证符咒打断并眩晕
        victim.energy = 500.0
        val c2Tiles = roomC2.buildableTiles()
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.TALISMAN_LAUNCHER, c2Tiles[0]))
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.TRAP_NET, c2Tiles[1]))

        val g = engine.state.ghost
        g.level = 3
        g.maxLevelReached = 3
        g.maxHp = GameBalanceConfig.ghostDef(3).maxHp
        g.hp = g.maxHp
        g.atk = GameBalanceConfig.ghostDef(3).atk
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomC2.id
        g.x = roomC2.door.outsidePos.x + 0.5f
        g.y = roomC2.door.outsidePos.y + 0.5f
        g.attackDurationOnCurrentDoor = 3.0f
        g.rageCooldown = 0f

        engine.step(0.05f)
        assertTrue("Talisman launcher should stun ghost & cancel Rage", g.stunTimer > 0f && !g.isRaging)
        assertEquals(GhostState.STUNNED, g.state)

        // 3. 验证残血撤退触发诱捕器定身 + 祭坛回血
        g.stunTimer = 0f
        g.state = GhostState.ATTACKING_DOOR
        g.hp = g.maxHp * 0.10f
        roomC2.door.hp = roomC2.door.maxHp
        engine.step(0.05f)
        assertTrue("Trap net should root retreating ghost", g.rootTimer > 0f)
        assertEquals(GhostState.RETREATING, g.state)

        g.rootTimer = 0f
        g.x = engine.state.ghostSpawnPos.x + 0.5f
        g.y = engine.state.ghostSpawnPos.y + 0.5f
        val hpBeforeHeal = g.hp
        repeat(10) { engine.step(0.05f) }
        assertTrue("Ghost should heal at spawn altar", g.hp > hpBeforeHeal)

        // 4. 验证破门入室淘汰舍友（ENTERING_ROOM -> !victim.isAlive）
        roomC2.buildings.clear()
        victim.coins = 0.0
        victim.energy = 0.0
        victim.repairSkillCooldown = 99f
        roomC2.emergencyRepairRemaining = 0f
        roomC2.door.shieldTimer = 0f
        g.hp = g.maxHp
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomC2.id
        g.x = roomC2.door.outsidePos.x + 0.5f
        g.y = roomC2.door.outsidePos.y + 0.5f
        g.atkTimer = 0.01f
        roomC2.door.hp = 1f
        repeat(80) {
            engine.step(0.05f)
            if (!victim.isAlive) return@repeat
        }
        assertTrue("C2 door should break", roomC2.door.isBroken)
        assertFalse("Victim in C2 should be eliminated", victim.isAlive)

        // 5. 验证天亮存活判胜
        engine.state.elapsedSeconds = engine.state.survivalLimitSeconds - 0.1f
        repeat(4) { engine.step(0.05f) }
        assertEquals(GamePhase.VICTORY, engine.state.phase)
        assertTrue(engine.state.rewardCoinsGranted > 0)
    }

    // =========================================================================
    // AC-5: 策略切换、相机平移缩放边界与蜜獾商店持久化
    // =========================================================================
    @Test
    fun ac5_strategiesSwapAndMetaStorePersistsUpgrades() {
        val store = MetaProgressStore(InMemoryKeyValueStore())
        val initialCoins = store.honeyBadgerCoins
        assertTrue(store.tryPurchaseUpgrade(HoneyBadgerUpgradeType.INITIAL_GOLD))
        assertTrue(store.tryPurchaseUpgrade(HoneyBadgerUpgradeType.ENERGY_DISCOUNT))
        assertTrue(store.honeyBadgerCoins < initialCoins)
        val bonuses = store.computeMetaBonuses()
        assertEquals(20, bonuses.initialGoldBonus)

        // 验证局外强化仅对人类玩家生效，AI 不白嫖；且电力折扣仅对科技建筑生效
        val playerEngine = GameEngine(
            MatchConfig(isSpectatorMode = false),
            metaBonuses = bonuses,
            random = Random(3)
        )
        assertEquals(40.0, playerEngine.state.survivors[0].coins, 0.01)
        assertEquals(20.0, playerEngine.state.survivors[1].coins, 0.01)
        assertEquals(16, GameBalanceConfig.buildCost(BuildingType.TURRET, 6, bonuses.energyCostMultiplier).second)
        assertEquals(58, GameBalanceConfig.buildCost(BuildingType.ENERGY_SHIELD, 1, bonuses.energyCostMultiplier).second)

        val greedyEngine = GameEngine(
            MatchConfig(isSpectatorMode = true, survivorStrategyId = "greedy", ghostStrategyId = "weakest_hunter", rulesPolicyId = "turbo_rules"),
            metaBonuses = bonuses,
            random = Random(5)
        )
        assertEquals(180f, greedyEngine.state.survivalLimitSeconds, 0.01f)
        assertEquals(20.0, greedyEngine.state.survivors.first().coins, 0.01)

        repeat(2400) { greedyEngine.step(0.05f) }
        val maxGold = greedyEngine.state.survivors.maxOf { it.totalGoldEarned }
        assertTrue(
            "Expected turbo greedy AI to earn >40 gold; maxGold=$maxGold, phase=${greedyEngine.state.phase}, elapsed=${greedyEngine.state.elapsedSeconds}",
            maxGold > 40.0
        )

        // 验证相机平移与多倍率缩放边界（最高 2.60f）
        val cam = CameraController(DormMapTemplates.MAP_WIDTH, DormMapTemplates.MAP_HEIGHT)
        cam.updateViewport(1080f, 1920f, 18f, 12f)
        val xBefore = cam.offsetX
        cam.panBy(-250f, -300f)
        assertFalse(cam.isFollowingPlayer)
        assertTrue(cam.offsetX != xBefore)
        cam.zoomBy(1.3f, 540f, 960f)
        assertTrue(cam.zoom > 1.0f)
        cam.zoomCentered(3.0f)
        assertEquals(2.60f, cam.zoom, 0.01f)
    }

    @Test
    fun ac3_newPropsMechanicsHolyWaterFrostTeslaMagnetEmpMine() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(99))
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val player = engine.state.player()!!
        roomB2.ownerSurvivorId = player.id
        roomB2.door.isClosed = true
        player.roomId = roomB2.id
        player.isSleeping = true
        player.x = roomB2.bedPos.x + 0.5f
        player.y = roomB2.bedPos.y + 0.5f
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

        player.coins = 5000.0
        player.energy = 2000.0
        val tiles = roomB2.buildableTiles()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, tiles[0]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.GOLD_MAGNET, tiles[1]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.HOLY_WATER, tiles[2]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.FROST_TURRET, tiles[3]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TESLA_COIL, tiles[4]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.EMP_JAMMER, tiles[5]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.BARBED_MINE, tiles[6]))

        // 1. 聚宝盆：Lv1 床(2金/秒) 加成 35% -> 至少 +3 金/秒
        assertTrue("Gold magnet should boost bed coinRate >= 3.0", player.coinRate >= 3.0)

        // 2. 圣水瓶 + 震撼地雷 + 寒冰塔 + 电磁线圈 + 干扰塔(免震撼瘫痪)
        engine.state.phase = GamePhase.PLAYING
        val g = engine.state.ghost
        g.level = 5
        g.maxLevelReached = 5
        g.maxHp = 3500f
        g.hp = 3500f
        g.atk = 1f
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        g.atkTimer = 0.01f
        g.shockCooldown = 0f
        g.attackDurationOnCurrentDoor = 4.0f
        roomB2.door.hp = roomB2.door.maxHp * 0.50f
        val doorHpBeforeHoly = roomB2.door.hp

        repeat(20) { engine.step(0.05f) } // 1.0s
        assertTrue("Holy water should heal door above 50%", roomB2.door.hp > doorHpBeforeHoly)
        assertTrue("Frost turret / Holy water should apply frostSlowTimer", g.frostSlowTimer > 0f)
        assertTrue("Tesla coil / Frost turret should damage ghost", g.hp < 3500f)
        assertEquals("EMP Jammer must protect turrets from Shock disable", 0f, roomB2.buildingAt(tiles[0])!!.disabledTimer, 0.001f)

        // 3. 门跌破 15% 触发震撼地雷引爆眩晕
        roomB2.door.hp = roomB2.door.maxHp * 0.10f
        g.atkTimer = 0.01f
        val hpBeforeMine = g.hp
        engine.step(0.05f)
        assertTrue("Barbed mine should chunk ghost HP (>= 10% maxHp)", g.hp <= hpBeforeMine - g.maxHp * 0.10f)
        assertTrue("Barbed mine should stun ghost", g.stunTimer > 0f)
        assertEquals(GhostState.STUNNED, g.state)
    }

    @Test
    fun ac2_playerCannotClipWallsOrClosedDoorsAndSlidesThroughDoorway() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(11))
        val player = engine.state.player()!!
        val roomC3 = engine.state.rooms.first { it.label == "C3" } // tiles x=16..17, y=18..24, left door at (15,21)->(16,21)

        // 让 AI 暂留在远离走廊处，避免抢房干扰
        for (idx in 1 until engine.state.survivors.size) {
            engine.state.survivors[idx].isAlive = false
        }

        // 1. 贴着 C3 实体左墙 (y=19.5, 无门洞) 持续向右推，严禁穿墙进入房间
        player.x = 15.5f
        player.y = 19.5f
        engine.setJoystick(1f, 0f)
        repeat(30) { engine.step(0.05f) }
        assertTrue("Player must stop outside C3 wall, got x=${player.x}", player.x <= 16.0f - 0.28f)
        assertTrue("Player walking should advance walkPhase", player.walkPhase > 0f)

        // 2. 斜向顶着左上角外角 (15.5, 17.5) 向 (+1, +1) 移动，严禁斜角切入房间内部
        player.x = 15.5f
        player.y = 17.5f
        player.vx = 0f
        player.vy = 0f
        engine.setJoystick(1f, 1f)
        repeat(20) { engine.step(0.05f) }
        val inC3AfterCorner = GridPos(player.x.toInt(), player.y.toInt()) in roomC3.floorTiles
        assertFalse("Player must not corner-clip into C3 at (${player.x}, ${player.y})", inC3AfterCorner)

        // 3. 稍微偏离门洞中心 (y=21.84, 略蹭门框下沿) 向右移动，门框引导应平滑带入 C3 室内
        player.x = 15.4f
        player.y = 21.84f
        player.vx = 0f
        player.vy = 0f
        engine.setJoystick(1f, 0f)
        repeat(25) { engine.step(0.05f) }
        assertTrue("Doorway assist should guide player cleanly into C3 (x>16.0), got x=${player.x}", player.x > 16.0f)

        // 4. 若 C3 门已归属他人并关门，从门外向右推不可穿过已关房门
        roomC3.ownerSurvivorId = engine.state.survivors[1].id
        roomC3.door.isClosed = true
        player.x = 15.4f
        player.y = 21.5f
        player.vx = 0f
        player.vy = 0f
        engine.setJoystick(1f, 0f)
        repeat(25) { engine.step(0.05f) }
        assertTrue("Closed door must block entry, got x=${player.x}", player.x <= 16.0f - 0.28f)

        // 5. 向左行走触发 facingLeft=true & isMoving=true；松手后平滑减速至停稳
        engine.setJoystick(-1f, 0f)
        repeat(8) { engine.step(0.05f) }
        assertTrue("Moving left must set facingLeft=true", player.facingLeft)
        assertTrue("Moving left must set isMoving=true", player.isMoving)
        engine.setJoystick(0f, 0f)
        repeat(20) { engine.step(0.05f) }
        assertEquals(0f, player.vx, 0.001f)
        assertEquals(0f, player.vy, 0.001f)
        assertFalse("Releasing joystick should settle isMoving=false", player.isMoving)
    }

    @Test
    fun ac4_earlyGameTwoLv1TurretsAndLv1DoorRepelLv1Ghost() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(2026))
        val roomC3 = engine.state.rooms.first { it.label == "C3" }
        val player = engine.state.player()!!
        roomC3.ownerSurvivorId = player.id
        roomC3.door.isClosed = true
        player.roomId = roomC3.id
        player.isSleeping = true
        player.x = roomC3.bedPos.x + 0.5f
        player.y = roomC3.bedPos.y + 0.5f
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

        // 用开局自带 20 金币造 2 座 1 级炮台（共 16 金），不升级门（仅 1 级门 220 HP）
        val nearDoorTiles = roomC3.buildableTiles().take(2)
        assertTrue(engine.tryBuild(roomC3.id, BuildingType.TURRET, nearDoorTiles[0]))
        assertTrue(engine.tryBuild(roomC3.id, BuildingType.TURRET, nearDoorTiles[1]))

        engine.state.phase = GamePhase.PLAYING
        val g = engine.state.ghost
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomC3.id
        g.x = roomC3.door.outsidePos.x + 0.5f
        g.y = roomC3.door.outsidePos.y + 0.5f

        var retreatedOrDied = false
        repeat(400) { // 最多 20s 交锋
            engine.step(0.05f)
            if (g.state == GhostState.RETREATING || g.state == GhostState.HEALING || g.state == GhostState.DEAD) {
                retreatedOrDied = true
                return@repeat
            }
        }
        assertTrue("2 Lv.1 turrets + Lv.1 door must repel Lv.1 ghost", retreatedOrDied)
        assertFalse("C3 Lv.1 door must not break against Lv.1 ghost", roomC3.door.isBroken)
        assertTrue("Player must survive early defense", player.isAlive)
    }

    @Test
    fun ac4_shockDisablesFrostAndTeslaAndSpectatorGrantsZeroReward() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = true), random = Random(77))
        val roomB2 = engine.state.rooms.first { it.label == "B2" }
        val roomC2 = engine.state.rooms.first { it.label == "C2" }
        val s1 = engine.state.survivors[0]
        val s2 = engine.state.survivors[1]

        roomB2.ownerSurvivorId = s1.id
        roomB2.door.isClosed = true
        s1.roomId = roomB2.id
        s1.isSleeping = true
        s1.coins = 5000.0
        s1.energy = 1000.0

        roomC2.ownerSurvivorId = s2.id
        roomC2.door.isClosed = true
        s2.roomId = roomC2.id
        s2.isSleeping = true
        s2.coins = 5000.0
        s2.energy = 1000.0

        for (idx in 2 until engine.state.survivors.size) {
            val s = engine.state.survivors[idx]
            val r = engine.state.rooms[idx + 6]
            r.ownerSurvivorId = s.id
            r.door.isClosed = true
            s.roomId = r.id
            s.isSleeping = true
            s.x = r.bedPos.x + 0.5f
            s.y = r.bedPos.y + 0.5f
        }

        val b2Tiles = roomB2.buildableTiles()
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TURRET, b2Tiles[0]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.FROST_TURRET, b2Tiles[1]))
        assertTrue(engine.tryBuild(roomB2.id, BuildingType.TESLA_COIL, b2Tiles[2]))

        val c2Tiles = roomC2.buildableTiles()
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.FROST_TURRET, c2Tiles[0]))
        assertTrue(engine.tryBuild(roomC2.id, BuildingType.EMP_JAMMER, c2Tiles[1]))

        engine.state.phase = GamePhase.PLAYING
        val g = engine.state.ghost
        g.level = 5
        g.maxLevelReached = 5
        g.maxHp = 6500f
        g.hp = 3500f
        g.state = GhostState.ATTACKING_DOOR
        g.targetRoomId = roomB2.id
        g.x = roomB2.door.outsidePos.x + 0.5f
        g.y = roomB2.door.outsidePos.y + 0.5f
        g.shockCooldown = 0f
        g.attackDurationOnCurrentDoor = 4.0f

        engine.step(0.05f)
        assertTrue("Turret in B2 should be disabled by Shock", roomB2.buildingAt(b2Tiles[0])!!.disabledTimer > 0f)
        assertTrue("Frost turret in B2 should be disabled by Shock", roomB2.buildingAt(b2Tiles[1])!!.disabledTimer > 0f)
        assertTrue("Tesla coil in B2 should be disabled by Shock", roomB2.buildingAt(b2Tiles[2])!!.disabledTimer > 0f)
        assertEquals("EMP jammer must protect C2 frost turret", 0f, roomC2.buildingAt(c2Tiles[0])!!.disabledTimer, 0.001f)

        // 观战模式胜利不发放蜜獾币
        engine.state.elapsedSeconds = engine.state.survivalLimitSeconds - 0.05f
        repeat(3) { engine.step(0.05f) }
        assertEquals(GamePhase.VICTORY, engine.state.phase)
        assertEquals(0, engine.state.rewardCoinsGranted)
    }

    @Test
    fun ac5_ghostInBloodPoolCannotBeTargetedOrDamaged() {
        val engine = GameEngine(MatchConfig(isSpectatorMode = false), random = Random(99))
        val nearRoom = engine.state.rooms.minBy {
            kotlin.math.hypot(
                it.centerX - (engine.state.ghostSpawnPos.x + 0.5f),
                it.centerY - (engine.state.ghostSpawnPos.y + 0.5f)
            )
        }
        val player = engine.state.player()!!
        nearRoom.ownerSurvivorId = player.id
        nearRoom.door.isClosed = true
        player.roomId = nearRoom.id
        player.isSleeping = true
        player.coins = 5000.0
        player.energy = 1000.0
        val tiles = nearRoom.buildableTiles()
        assertTrue(engine.tryBuild(nearRoom.id, BuildingType.TURRET, tiles[0]))
        assertTrue(engine.tryBuild(nearRoom.id, BuildingType.FROST_TURRET, tiles[1]))
        assertTrue(engine.tryBuild(nearRoom.id, BuildingType.TESLA_COIL, tiles[2]))
        assertTrue(engine.tryBuild(nearRoom.id, BuildingType.GUILLOTINE, tiles[3]))

        engine.state.phase = GamePhase.PLAYING
        val g = engine.state.ghost
        g.x = engine.state.ghostSpawnPos.x + 0.5f
        g.y = engine.state.ghostSpawnPos.y + 0.5f
        g.hp = g.maxHp * 0.15f
        g.state = GhostState.RETREATING
        val hpBefore = g.hp

        // Even an already-in-flight projectile arriving inside the blood pool deals zero damage.
        engine.state.projectiles.add(
            com.mgss.haunteddorm.game.model.Projectile(
                id = 99999,
                fromX = nearRoom.centerX,
                fromY = nearRoom.centerY,
                x = g.x,
                y = g.y,
                speed = 13f,
                damage = 250f,
                colorHex = 0xFF4ADE80L,
                radius = 0.15f,
                turretLevel = 5,
                sourceRoomId = nearRoom.id
            )
        )
        engine.step(0.05f)
        assertTrue("Projectile reaching ghost in blood pool must dissipate", engine.state.projectiles.isEmpty())
        assertTrue("Ghost inside blood pool must not take damage", g.hp >= hpBefore)
        assertEquals(0, engine.state.effects.count { it.type == com.mgss.haunteddorm.game.model.VisualEffectType.TESLA_ARC || it.type == com.mgss.haunteddorm.game.model.VisualEffectType.GUILLOTINE_SLASH })

        // Direct damageGhost call while HEALING must be ignored too.
        val hpHealing = g.hp
        g.state = GhostState.HEALING
        engine.state.projectiles.add(
            com.mgss.haunteddorm.game.model.Projectile(
                id = 99998,
                fromX = nearRoom.centerX,
                fromY = nearRoom.centerY,
                x = g.x,
                y = g.y,
                speed = 13f,
                damage = 500f,
                colorHex = 0xFFFF3B5CL,
                radius = 0.15f,
                turretLevel = 10,
                sourceRoomId = nearRoom.id
            )
        )
        engine.step(0.05f)
        assertTrue("Ghost in HEALING blood pool must not take damage", g.hp >= hpHealing)
        val hpDirect = g.hp
        engine.damageGhost(500f, nearRoom, player, showPopup = true, isExecute = true)
        assertEquals(hpDirect, g.hp, 0.001f)
    }
}
