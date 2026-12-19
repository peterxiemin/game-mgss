package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.config.InMemoryKeyValueStore
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.DoorSide
import com.mgss.haunteddorm.game.model.FloatingText
import com.mgss.haunteddorm.game.model.GameAlert
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.Projectile
import com.mgss.haunteddorm.game.model.VisualEffect
import com.mgss.haunteddorm.game.model.VisualEffectType
import com.mgss.haunteddorm.ui.CameraController
import com.mgss.haunteddorm.ui.gl3d.Camera3DController
import com.mgss.haunteddorm.ui.gl3d.DormSceneMeshBuilder
import com.mgss.haunteddorm.ui.gl3d.Frustum3D
import com.mgss.haunteddorm.ui.gl3d.Mat4
import com.mgss.haunteddorm.ui.gl3d.Model3DRegistry
import com.mgss.haunteddorm.ui.gl3d.ObjMeshLoader
import com.mgss.haunteddorm.ui.gl3d.ParsedObjMesh
import com.mgss.haunteddorm.ui.gl3d.PitchPreset
import com.mgss.haunteddorm.ui.gl3d.RangePreview3D
import com.mgss.haunteddorm.ui.gl3d.Ray3D
import com.mgss.haunteddorm.ui.gl3d.RenderMode3D
import com.mgss.haunteddorm.ui.gl3d.SnapshotBuilder3D
import com.mgss.haunteddorm.ui.gl3d.Vec3
import com.mgss.haunteddorm.ui.gl3d.WorldPick3D
import com.mgss.haunteddorm.ui.gl3d.buildingModelKeys
import com.mgss.haunteddorm.ui.gl3d.center3D
import com.mgss.haunteddorm.ui.gl3d.doorCenter3D
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Upgrade3DTest {
    @Test
    fun perspectiveInverseAndGroundProjectionRoundTrip() {
        val target = Vec3(4f, 0f, 3f)
        val eye = Vec3(10f, 8f, 14f)
        val viewProjection = Mat4.perspective(50f, 0.6f, 0.1f, 120f) * Mat4.lookAt(eye, target)
        val inverse = requireNotNull(viewProjection.invert())
        assertTrue(viewProjection.toFloatArray().all { it.isFinite() })
        assertTrue(inverse.toFloatArray().all { it.isFinite() })
        val identity = viewProjection * inverse
        for (i in 0 until 16) assertEquals(if (i % 5 == 0) 1f else 0f, identity[i], 0.001f)
        assertPoint(Vec3(1f, 2f, 3f), requireNotNull(Mat4.translate(1f, 2f, 3f).transformPoint(Vec3.ZERO)))
        assertPoint(Vec3(0f, 0f, -1f), requireNotNull(Mat4.rotateY(90f).transformPoint(Vec3(1f, 0f, 0f))))
        assertPoint(Vec3(0f, 0f, 1f), requireNotNull(Mat4.rotateX(90f).transformPoint(Vec3.UP)))

        val point = Vec3(6.37f, 0f, 3.58f)
        val projected = requireNotNull(viewProjection.projectToScreen(point, 600f, 1000f))
        val ray = requireNotNull(Ray3D.screenToRay(projected.x, projected.y, 600f, 1000f, inverse))
        assertPoint(point, requireNotNull(ray.intersectGroundPlane()))
        assertNull(Ray3D.screenToRay(100f, 100f, 0f, 100f, inverse))
        assertNull(viewProjection.projectToScreen(point, Float.NaN, 1000f))
        assertNull(Mat4.scale(0f, 1f, 1f).invert())
        assertNull(Ray3D(Vec3.UP, Vec3(1f, 0f, 0f)).intersectGroundPlane())
        assertNull(Ray3D(Vec3(2f, 2f, 2f), Vec3.UP).intersectAabb(Vec3.ZERO, Vec3(1f, 1f, 1f)))
        assertEquals(Vec3.ZERO, Vec3.ZERO.normalized())

        // Zero-allocation normal matrix ((upper3x3)^T * N == I) & Frustum3D culling checks
        val model16 = FloatArray(16)
        Mat4.writeTransform(3f, 0f, 4f, 1.5f, 0.8f, 2.0f, 90f, model16)
        val normal9 = FloatArray(9)
        Mat4.writeNormalMat3(model16, normal9)
        assertTrue(normal9.all { it.isFinite() })
        for (r in 0..2) for (c in 0..2) {
            var dot = 0f
            for (k in 0..2) dot += model16[r * 4 + k] * normal9[c * 3 + k]
            assertEquals(if (r == c) 1f else 0f, dot, 0.001f)
        }
        val transformedNormal = Vec3(normal9[0], normal9[1], normal9[2]).normalized()
        assertPoint(Vec3(0f, 0f, -1f), transformedNormal)
        val mvpOut = FloatArray(16)
        Mat4.writeMultiply(viewProjection, model16, mvpOut)
        assertTrue(mvpOut.all { it.isFinite() })
        val frustum = Frustum3D.fromViewProjection(viewProjection)
        assertTrue(frustum.isSphereVisible(target, 1.0f))
        assertFalse(frustum.isSphereVisible(Vec3(10f, 8f, 25f), 0.5f))

        // Verify pose matrix pitch=+90 leans local UP forward along +Z and stays orthonormal
        val pose16 = FloatArray(16)
        Mat4.writeTransformPose(0f, 0f, 0f, 1f, 1f, 1f, 0f, 90f, 0f, pose16)
        assertPoint(Vec3(0f, 0f, 1f), Vec3(pose16[4], pose16[5], pose16[6]))
        Mat4.writeTransformPose(2f, 1f, -3f, 1f, 1f, 1f, 35f, 12f, -6f, pose16)
        val cx = Vec3(pose16[0], pose16[1], pose16[2])
        val cy = Vec3(pose16[4], pose16[5], pose16[6])
        val cz = Vec3(pose16[8], pose16[9], pose16[10])
        assertEquals(1f, cx.length(), 0.001f)
        assertEquals(1f, cy.length(), 0.001f)
        assertEquals(1f, cz.length(), 0.001f)
        assertEquals(0f, cx.dot(cy), 0.001f)
        assertEquals(0f, cy.dot(cz), 0.001f)
    }

    @Test
    fun cameraClampsMovesInYawBasisAndPreservesClassicZoom() {
        val camera = Camera3DController(40, 50)
        camera.updateViewport(600f, 1000f)
        assertEquals(15.5f, camera.distance, 0f)
        camera.zoomBy(1000f)
        camera.setPitchPreset(-100f)
        settle(camera)
        assertEquals(8.5f, camera.distance, 0.001f)
        assertEquals(28f, camera.pitchDeg, 0.001f)
        camera.zoomCentered(0.0001f)
        camera.setPitchPreset(150f)
        camera.rotateYawBy(-725f)
        camera.stepSmooth(0.02f)
        assertTrue("Yaw should turn backward through zero", camera.yawDeg in 355f..359.99f)
        settle(camera)
        assertEquals(36f, camera.distance, 0.001f)
        assertEquals(78f, camera.pitchDeg, 0.001f)
        assertEquals(355f, camera.yawDeg, 0.001f)
        camera.rotateYawBy(5f)
        settle(camera)
        assertEquals(0f, camera.yawDeg, 0.001f)

        camera.centerOnWorld(20f, 25f)
        camera.isFollowingGhost = true
        camera.panByScreen(70f, 0f)
        val delta = 20f - camera.targetX
        assertTrue(delta > 0.1f)
        assertEquals(25f, camera.targetZ, 0.002f)
        assertFalse(camera.isFollowingGhost)
        camera.centerOnWorld(20f, 25f)
        camera.stepRotateYaw(90f)
        settle(camera)
        camera.panByScreen(70f, 0f)
        assertEquals(20f, camera.targetX, 0.002f)
        assertEquals(25f + delta, camera.targetZ, 0.004f)

        val quad = camera.visibleGroundQuad()
        assertEquals(4, quad.size)
        assertEquals(4, quad.distinct().size)
        assertTrue(quad.all { (x, z) -> x in 0f..40f && z in 0f..50f })
        camera.jumpFromMiniMap(-0.5f, 2f)
        assertEquals(0f, camera.targetX, 0f)
        assertEquals(50f, camera.targetZ, 0f)
        assertTrue(camera.yawDeg >= 0f && camera.yawDeg < 360f)

        // Inertial fling should smoothly coast and remain clamped in map bounds
        camera.rotateYawBy(-camera.yawDeg)
        settle(camera)
        camera.centerOnWorld(20f, 25f)
        camera.flingByScreen(-2000f, 0f)
        camera.stepSmooth(1f / 60f)
        val midX = camera.targetX
        assertTrue(midX > 20f)
        settle(camera)
        assertTrue(camera.targetX >= midX && camera.targetX <= 40f)
        assertTrue(camera.targetZ in 0f..50f)

        val classic = CameraController(40, 50)
        classic.updateViewport(600f, 1000f, 20f, 25f)
        classic.zoomCentered(1000f)
        assertEquals(2.60f, classic.zoom, 0f)
    }

    @Test
    fun rayPickingHitsBothDoorOrientationsBeforeGroundAndHitsTheBed() {
        val state = GameEngine(random = Random(5)).state
        val camera = Camera3DController(state.mapWidth, state.mapHeight)
        camera.updateViewport(750f, 1400f)
        camera.setPitchPreset(78f)
        settle(camera)
        val rooms = listOf(
            state.rooms.first { it.door.doorSide in setOf(DoorSide.LEFT, DoorSide.RIGHT) },
            state.rooms.first { it.door.doorSide in setOf(DoorSide.TOP, DoorSide.BOTTOM) }
        )
        for (room in rooms) {
            camera.centerOnWorld(room.centerX, room.centerY)
            val doorTop = doorCenter3D(room.door) + Vec3.UP * 1.1f
            val doorPixel = requireNotNull(camera.frame().project(doorTop))
            val hit = camera.pickWorld(doorPixel.x, doorPixel.y, room) as WorldPick3D.Door
            assertEquals(room.id, hit.roomId)
            assertPoint(doorTop, hit.point)
            assertTrue(camera.pickWorld(doorPixel.x, doorPixel.y, null) is WorldPick3D.Ground)
            room.door.isBroken = true
            assertFalse(camera.pickWorld(doorPixel.x, doorPixel.y, room) is WorldPick3D.Door)
            room.door.isBroken = false

            val bedTop = room.bedPos.center3D(0.75f)
            val bedPixel = requireNotNull(camera.frame().project(bedTop))
            val bed = camera.pickWorld(bedPixel.x, bedPixel.y, room) as WorldPick3D.Bed
            assertEquals(room.bedPos, bed.tile)
            assertPoint(bedTop, bed.point)
        }

        val target = Vec3(17.35f, 0f, 20.68f)
        camera.centerOnWorld(target.x, target.z)
        val groundPixel = requireNotNull(camera.frame().project(target))
        val ground = camera.pickWorld(groundPixel.x, groundPixel.y, null) as WorldPick3D.Ground
        assertEquals(GridPos(17, 20), ground.tile)
        assertPoint(target, ground.point)
        assertEquals(WorldPick3D.Miss, camera.pickWorld(Float.NaN, 10f, null))
    }

    @Test
    fun manifestRegistersAllAssetsAndMeshesMatchTheirMetadata() {
        val assets = assetDirectory()
        val manifest = Model3DRegistry.parseManifest(File(assets, "models/manifest.json").readText())
        assertEquals(3, manifest.schemaVersion)
        val expected = buildingModelKeys.values.toSet() + setOf(
            "ghost", "survivor_0", "survivor_1", "survivor_2", "bed", "door_wood", "door_iron", "altar"
        )
        assertEquals((BuildingType.BUILDABLE_BASIC + BuildingType.BUILDABLE_TECH).toSet(), buildingModelKeys.keys)
        assertEquals(27, manifest.models.size)
        assertEquals(expected, manifest.models.keys)
        assertEquals(expected + setOf("sleeper_0", "sleeper_1", "sleeper_2"), manifest.baseMeshes.keys)
        assertEquals(setOf("corridor", "room_wood", "dorm_wall", "altar_rune"), manifest.textures.keys)
        assertTrue(manifest.models.values.all {
            it.displayName.isNotBlank() && it.scale > 0f && it.renderMode == RenderMode3D.OBJ && it.spriteRes == null
        })
        assertTrue(manifest.models.getValue("turret").rotatesToTarget)
        assertTrue(manifest.models.getValue("tech_frost_turret").rotatesToTarget)

        var meshBytes = 0L
        val parsedMeshes = mutableMapOf<String, ParsedObjMesh>()
        for ((key, entry) in manifest.baseMeshes) {
            val obj = requiredFile(assets, entry.obj)
            val mtl = requiredFile(assets, entry.mtl)
            meshBytes += obj.length() + mtl.length()
            val mesh = ObjMeshLoader.parse(obj.readText(), mtl.readText())
            parsedMeshes[key] = mesh
            assertMesh(mesh, entry.triangles)
            assertPoint(entry.minBounds, mesh.minBounds)
            assertPoint(entry.maxBounds, mesh.maxBounds)
        }
        val textured = parsedMeshes.filterValues { it.albedo != null }
        assertEquals(
            setOf(
                "ghost", "survivor_0", "survivor_1", "survivor_2",
                "bed", "door_wood", "door_iron", "altar", "turret",
                "sleeper_0", "sleeper_1", "sleeper_2"
            ),
            textured.keys
        )
        for ((key, mesh) in textured) {
            assertEquals("${key}_albedo.png", mesh.albedo)
            val atlas = ImageIO.read(requiredFile(assets, "models/${mesh.albedo}"))
            val expectedSize = if (key == "ghost") 1024 else 512
            assertEquals(expectedSize, atlas.width)
            assertEquals(expectedSize, atlas.height)
        }
        assertTrue(meshBytes < 2_000_000)
        assertTrue(parsedMeshes.getValue("turret").materialRanges.keys.any { it.startsWith("head_") })
        assertTrue(parsedMeshes.getValue("tech_frost_turret").materialRanges.keys.any { it.startsWith("head_") })
        for (doorKey in listOf("door_wood", "door_iron")) {
            val mats = parsedMeshes.getValue(doorKey).materialRanges.keys
            assertTrue(mats.any { it.startsWith("door_frame") })
            assertTrue(mats.any { it.startsWith("door_slab") })
        }
        assertDoorStraight(parsedMeshes.getValue("door_wood"), "door_wood")
        assertDoorStraight(parsedMeshes.getValue("door_iron"), "door_iron")
        assertTurretAlignedAndCentered(parsedMeshes.getValue("turret"))
        for (sleeperKey in listOf("sleeper_0", "sleeper_1", "sleeper_2")) {
            val sleeper = parsedMeshes.getValue(sleeperKey)
            assertTrue("$sleeperKey minY should sit on mattress", sleeper.minBounds.y >= 0.25f)
            assertTrue("$sleeperKey width must fit bed rails", abs(sleeper.minBounds.x) <= 0.36f && abs(sleeper.maxBounds.x) <= 0.36f)
        }
        var textureBytes = 0L
        for (path in manifest.textures.values) {
            val file = requiredFile(assets, path)
            textureBytes += file.length()
            val image = ImageIO.read(file)
            assertNotNull(image)
            assertEquals(512, image.width)
            assertEquals(512, image.height)
        }
        assertTrue(textureBytes < 1_000_000)
    }

    @Test
    fun objSupportsMixedFaceFormsAndInvalidOverridesFallBackToTheBase() {
        val obj = """
            v 0 0 0
            v 0 0 1
            v 1 0 1
            v 1 0 0
            vt 0.2 0.4
            vn 0 3 0
            usemtl test
            f -4/1/1 -3//1 -2/1 -1
        """.trimIndent()
        val mtl = "newmtl test\nKd 0.2 0.4 0.8\nKe 0.5 0.1 0.2\nd 0.7"
        val mesh = ObjMeshLoader.parse(obj, mtl)
        assertMesh(mesh, 2)
        assertEquals(0.2f, mesh.vertices[6], 0f)
        assertEquals(0.4f, mesh.vertices[7], 0f)
        assertEquals(0.8f, mesh.vertices[10], 0f)
        assertEquals(0.7f, mesh.vertices[11], 0f)
        assertEquals(0.5f, mesh.vertices[12], 0f)
        assertTrue(runCatching { ObjMeshLoader.parse(obj.replace("-4/1/1", "-5/1/1"), mtl) }.isFailure)
        assertTrue(runCatching { ObjMeshLoader.parse(obj.replace("v 0 0 1", "v 0 NaN 1"), mtl) }.isFailure)

        val assets = assetDirectory()
        val manifest = Model3DRegistry.parseManifest(File(assets, "models/manifest.json").readText())
        val bed = manifest.models.getValue("bed")
        fun withOverride(path: String) = manifest.copy(models = manifest.models + ("bed" to bed.copy(overrideObj = path)))
        val warnings = mutableListOf<String>()
        val registry = Model3DRegistry(
            withOverride("models/corrupt.obj"),
            { path -> if (path == "models/corrupt.obj") "v NaN 0 0" else File(assets, path).readText() },
            { message, _ -> warnings.add(message) }
        )
        val resolved = registry.resolve("bed")
        assertFalse(resolved.isOverride)
        assertMesh(requireNotNull(resolved.mesh), manifest.baseMeshes.getValue("bed").triangles)
        assertEquals(1, warnings.size)
        val traversal = Model3DRegistry(withOverride("../forbidden.obj"), { path ->
            assertFalse(path.contains(".."))
            File(assets, path).readText()
        })
        assertFalse(traversal.resolve("bed").isOverride)
        val replacement = Model3DRegistry(withOverride("models/replacement.obj"), { path ->
            assertEquals("models/replacement.obj", path)
            obj
        }).resolve("bed")
        assertTrue(replacement.isOverride)
        assertMesh(requireNotNull(replacement.mesh), 2)
        val placeholder = Model3DRegistry(withOverride("models/missing.obj"), { error("Missing asset $it") }).resolve("bed")
        assertFalse(placeholder.isOverride)
        assertMesh(requireNotNull(placeholder.mesh), 12)
    }

    @Test
    fun staticMeshesCoverAllSixteenRoomsAndEveryCorridorTile() {
        val state = GameEngine(random = Random(7)).state
        val player = requireNotNull(state.player())
        val owned = state.rooms.first()
        player.roomId = owned.id
        val geometry = DormSceneMeshBuilder.buildStaticMapGeometry(state)
        val roomTiles = state.rooms.flatMap { it.floorTiles }.toSet()
        assertEquals(16, geometry.roomFloorBatches.size)
        assertEquals(owned.id, geometry.roomFloorBatches.single { it.isPlayerRoom }.roomId)
        assertMesh(geometry.roomFloors, roomTiles.size * 2)
        assertMesh(geometry.corridor, (state.mapWidth * state.mapHeight - roomTiles.size) * 2)
        val expectedCorridor = buildSet {
            for (z in 0 until state.mapHeight) for (x in 0 until state.mapWidth) {
                val tile = GridPos(x, z)
                if (tile !in roomTiles) add(tile)
            }
        }
        assertEquals(expectedCorridor, meshTiles(geometry.corridor, 0, geometry.corridor.vertexCount))
        assertTrue(state.ghostSpawnPos in expectedCorridor)
        for (batch in geometry.roomFloorBatches) {
            val room = requireNotNull(state.roomById(batch.roomId))
            assertEquals(room.floorTiles, meshTiles(geometry.roomFloors, batch.range.firstVertex, batch.range.vertexCount))
        }
        val walls = state.rooms.sumOf { it.wallSegments.size }
        assertMesh(geometry.walls, walls * 8)
        assertMesh(geometry.wallCaps, walls * 10)
        assertEquals(0.86f, geometry.wallCaps.maxBounds.y, 0.001f)
        assertMesh(geometry.altarDecal, 2)
        assertEquals(2.3f, geometry.altarDecal.maxBounds.x - geometry.altarDecal.minBounds.x, 0.001f)
        val standee = DormSceneMeshBuilder.standee().vertices
        assertEquals(1f, standee[1], 0f)
        assertEquals(0f, standee[7], 0f)
        val bottom = 2 * ParsedObjMesh.FLOATS_PER_VERTEX
        assertEquals(0f, standee[bottom + 1], 0f)
        assertEquals(1f, standee[bottom + 7], 0f)
    }

    @Test
    fun preferenceRoundTripsThroughTheExistingStore() {
        val store = InMemoryKeyValueStore()
        assertTrue(MetaProgressStore(store).prefer3DMode)
        MetaProgressStore(store).prefer3DMode = false
        assertFalse(MetaProgressStore(store).prefer3DMode)
        assertEquals(0, store.getInt("prefer_3d_mode", -1))
        MetaProgressStore(store).prefer3DMode = true
        assertTrue(MetaProgressStore(store).prefer3DMode)
        assertEquals(1, store.getInt("prefer_3d_mode", -1))
    }

    @Test
    fun simulatedMatchSnapshotsAreDetachedAndBedTransitionIsSmooth() {
        val engine = GameEngine(random = Random(19))
        val state = engine.state
        val player = requireNotNull(state.player())
        val camera = Camera3DController(state.mapWidth, state.mapHeight)
        camera.enterCountdownFollow(player.x, player.y)
        assertEquals(PitchPreset.LOW_ANGLE, camera.pitchPreset)
        assertEquals(34f, camera.pitchDeg, 0f)
        assertEquals(11.8f, camera.distance, 0f)
        assertTrue(camera.isFollowingPlayer)
        engine.setJoystick(1f, 0f)
        repeat(12) {
            engine.step(1f / 60f)
            camera.smoothFollowWorld(player.x, player.y, 1f / 60f)
        }
        engine.setJoystick(0f, 0f)
        val countdown = SnapshotBuilder3D.capture(state, camera.frame())
        assertEquals(GamePhase.COUNTDOWN, countdown.phase)
        val pSnap = requireNotNull(countdown.survivors.firstOrNull { it.id == player.id && it.isPlayer })
        assertTrue(pSnap.facingYawDeg.isFinite())
        val room = state.rooms.first { it.ownerSurvivorId == null }
        player.x = room.bedPos.x + 0.5f
        player.y = room.bedPos.y + 0.5f
        assertTrue(engine.enterBedInCurrentRoom())
        camera.onPlayerEnteredBed(room.centerX, room.centerY)
        camera.stepSmooth(1f / 60f)
        assertEquals(PitchPreset.TACTICAL, camera.pitchPreset)
        assertTrue(camera.pitchDeg > 34f && camera.pitchDeg < 52f)
        assertTrue(camera.distance > 11.8f && camera.distance < 15.5f)
        assertFalse(camera.isFollowingPlayer)
        settle(camera)
        assertEquals(52f, camera.pitchDeg, 0.001f)
        assertEquals(15.5f, camera.distance, 0.001f)
        assertEquals(room.centerX, camera.targetX, 0.001f)
        assertEquals(room.centerY, camera.targetZ, 0.001f)

        player.coins = 10_000.0
        player.energy = 10_000.0
        val buildAt = room.buildableTiles().first()
        assertTrue(engine.tryBuild(room.id, BuildingType.TURRET, buildAt))
        room.buildingAt(buildAt)!!.disabledTimer = 1f
        room.door.shieldTimer = 2f
        room.door.hitFlashTimer = 0.2f
        room.door.underAttackTimer = 0.5f
        state.phase = GamePhase.PLAYING
        state.ghost.apply {
            this.state = GhostState.ATTACKING_DOOR
            rageTimer = 1f
            frostSlowTimer = 1f
            rootTimer = 1f
            stunTimer = 1f
        }
        val color = 0xFF40C4FFL
        state.projectiles.add(Projectile(1000, player.x, player.y, player.x, player.y, 10f, 5f, color, 0.1f, 1, room.id, isFrost = true))
        for (type in VisualEffectType.entries) {
            state.effects.add(VisualEffect(1100 + type.ordinal, type, player.x, player.y, radius = 1f, colorHex = color, life = 1f, maxLife = 2f))
        }
        state.floatingTexts.add(FloatingText(1200, player.x, player.y, "-20", color, 0.5f, 1f))
        state.alerts.add(GameAlert(1300, "警报", true, 1f))
        val capture = SnapshotBuilder3D.capture(state, camera.frame(), selectedTile = buildAt, previewRange = buildAt to 4f)
        val own = capture.rooms.single { it.isPlayerRoom }
        assertEquals(16, capture.rooms.size)
        assertEquals(player.avatarIndex, requireNotNull(own.bed.sleepingAvatar))
        assertEquals(player.colorHex, requireNotNull(own.bed.blanketColor))
        assertTrue(own.door.closed && own.door.shield == 2f && own.door.canUpgrade)
        assertTrue(own.buildings.single().disabled)
        assertTrue(own.buildings.single().canUpgrade)
        assertEquals(state.rooms.sumOf { it.buildings.size }, capture.rooms.sumOf { it.buildings.size })
        assertEquals(state.survivors.count { it.isAlive && !it.isSleeping }, capture.survivors.size)
        assertTrue(capture.survivors.none { it.isPlayer })
        assertTrue(capture.ghost.raging && capture.ghost.frosted && capture.ghost.stunned && capture.ghost.rooted)
        assertTrue(capture.projectiles.single { it.id == 1000 }.frost)
        assertEquals(VisualEffectType.entries.toSet(), capture.effects.map { it.type }.toSet())
        assertEquals("-20", capture.floatingTexts.last().text)
        assertEquals(buildAt, capture.selectedTile)
        assertEquals(RangePreview3D(buildAt, 4f), capture.previewRange)
        assertTrue(capture.dangerAlert && capture.playerDoorDanger == 0.5f)

        state.projectiles.clear()
        state.effects.clear()
        state.floatingTexts.clear()
        room.buildings.clear()
        room.door.shieldTimer = 0f
        state.ghost.rageTimer = 0f
        assertTrue(capture.projectiles.isNotEmpty() && capture.effects.isNotEmpty() && capture.floatingTexts.isNotEmpty())
        assertTrue(own.buildings.isNotEmpty() && own.door.shield > 0f && capture.ghost.raging)
        assertTrue(countdown.survivors.any { it.id == player.id })
        assertTrue(runCatching { (capture.rooms as MutableList<*>).clear() }.isFailure)
    }

    private fun assertDoorStraight(door: ParsedObjMesh, name: String) {
        val stride = ParsedObjMesh.FLOATS_PER_VERTEX
        val count = door.vertexCount
        var sumX = 0.0
        var sumZ = 0.0
        for (v in 0 until count) {
            val idx = v * stride
            sumX += door.vertices[idx]
            sumZ += door.vertices[idx + 2]
        }
        val meanX = sumX / count
        val meanZ = sumZ / count
        var cov = 0.0
        var varX = 0.0
        var varZ = 0.0
        for (v in 0 until count) {
            val idx = v * stride
            val dx = door.vertices[idx] - meanX
            val dz = door.vertices[idx + 2] - meanZ
            cov += dx * dz
            varX += dx * dx
            varZ += dz * dz
        }
        val corr = cov / sqrt(varX * varZ)
        assertTrue("$name X-Z correlation should be < 0.10, got $corr", abs(corr) < 0.10)
    }

    private fun assertTurretAlignedAndCentered(turret: ParsedObjMesh) {
        val stride = ParsedObjMesh.FLOATS_PER_VERTEX
        var baseMinX = Float.MAX_VALUE
        var baseMaxX = -Float.MAX_VALUE
        var baseMinZ = Float.MAX_VALUE
        var baseMaxZ = -Float.MAX_VALUE
        val headPoints = mutableListOf<Pair<Float, Float>>()
        for ((mat, ranges) in turret.materialRanges) {
            val isHead = mat.startsWith("head_")
            for (range in ranges) {
                for (v in range.firstVertex until range.firstVertex + range.vertexCount) {
                    val idx = v * stride
                    val x = turret.vertices[idx]
                    val z = turret.vertices[idx + 2]
                    if (isHead) {
                        headPoints.add(x to z)
                    } else {
                        baseMinX = minOf(baseMinX, x)
                        baseMaxX = maxOf(baseMaxX, x)
                        baseMinZ = minOf(baseMinZ, z)
                        baseMaxZ = maxOf(baseMaxZ, z)
                    }
                }
            }
        }
        val baseMidX = (baseMinX + baseMaxX) * 0.5f
        val baseMidZ = (baseMinZ + baseMaxZ) * 0.5f
        assertTrue("turret base center ($baseMidX, $baseMidZ) must be near origin", abs(baseMidX) < 0.05f && abs(baseMidZ) < 0.05f)
        val barrelTips = headPoints.sortedByDescending { (x, z) -> hypot(x, z) }.take(60)
        val meanX = barrelTips.map { it.first }.average()
        val meanZ = barrelTips.map { it.second }.average()
        assertTrue("turret barrels must point along +Z, got ($meanX, $meanZ)", meanZ > 0.30 && abs(meanX) < 0.05)
    }

    private fun settle(camera: Camera3DController) = repeat(180) { camera.stepSmooth(1f / 60f) }

    private fun assertPoint(expected: Vec3, actual: Vec3) {
        assertTrue("Expected $expected, got $actual", (expected - actual).length() < 0.01f)
    }

    private fun assertMesh(mesh: ParsedObjMesh, triangleCount: Int) {
        assertTrue(mesh.vertices.all { it.isFinite() })
        assertEquals(triangleCount, mesh.triangleCount)
        assertEquals(triangleCount * 3, mesh.vertexCount)
        val stride = ParsedObjMesh.FLOATS_PER_VERTEX
        assertEquals(mesh.vertexCount * stride, mesh.vertices.size)
        for (i in 0 until mesh.vertices.size step stride) {
            val n = Vec3(mesh.vertices[i + 3], mesh.vertices[i + 4], mesh.vertices[i + 5])
            assertTrue(abs(n.length() - 1f) < 0.001f)
        }
    }

    private fun meshTiles(mesh: ParsedObjMesh, first: Int, count: Int): Set<GridPos> =
        (first until first + count step 6).mapTo(mutableSetOf()) { i ->
            val index = i * ParsedObjMesh.FLOATS_PER_VERTEX
            GridPos(mesh.vertices[index].toInt(), mesh.vertices[index + 2].toInt())
        }

    private fun assetDirectory(): File = listOf(File("app/src/main/assets"), File("src/main/assets"))
        .first { File(it, "models/manifest.json").isFile }

    private fun requiredFile(root: File, path: String) = File(root, path).also {
        assertTrue("Asset is missing or empty: $it", it.isFile && it.length() > 0)
    }
}
