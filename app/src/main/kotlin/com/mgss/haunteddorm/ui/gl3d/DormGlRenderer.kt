package com.mgss.haunteddorm.ui.gl3d

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30 as GL
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import com.mgss.haunteddorm.game.model.VisualEffectType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class DormGlRenderer(
    context: Context,
    private val geometry: StaticMapGeometry3D,
    private val onRenderError: (Throwable) -> Unit
) : GLSurfaceView.Renderer {
    private class GpuMesh(val vao: Int, val count: Int, val albedo: Int, materialRanges: Map<String, List<MeshRange3D>>) {
        val staticBaseRanges: List<MeshRange3D> = mergeRanges(materialRanges) { !it.startsWith("head_") }
        val rotatingHeadRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it.startsWith("head_") }
        val doorFrameRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it.startsWith("door_frame") }
        val doorSlabRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it.startsWith("door_slab") }
        val altarBaseRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it != "altar_crystal" }
        val altarCrystalRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it == "altar_crystal" }
        val sleeperBodyRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it != "sleeper_blanket" }
        val sleeperBlanketRanges: List<MeshRange3D> = mergeRanges(materialRanges) { it == "sleeper_blanket" }

        private companion object {
            fun mergeRanges(rangesMap: Map<String, List<MeshRange3D>>, include: (String) -> Boolean): List<MeshRange3D> {
                val collected = mutableListOf<MeshRange3D>()
                for ((name, list) in rangesMap) if (include(name)) collected.addAll(list)
                if (collected.size <= 1) return collected
                collected.sortBy { it.firstVertex }
                val merged = ArrayList<MeshRange3D>(collected.size)
                var cur = collected[0]
                for (i in 1 until collected.size) {
                    val next = collected[i]
                    if (next.firstVertex == cur.firstVertex + cur.vertexCount) {
                        cur = MeshRange3D(cur.firstVertex, cur.vertexCount + next.vertexCount)
                    } else {
                        merged.add(cur)
                        cur = next
                    }
                }
                merged.add(cur)
                return merged
            }
        }
    }

    private class Program(val id: Int) {
        val uMvp = GL.glGetUniformLocation(id, "uMvp")
        val uModel = GL.glGetUniformLocation(id, "uModel")
        val uNormalMat = GL.glGetUniformLocation(id, "uNormalMat")
        val uAnimParams = GL.glGetUniformLocation(id, "uAnimParams")
        val uCameraPos = GL.glGetUniformLocation(id, "uCameraPos")
        val uLightDir = GL.glGetUniformLocation(id, "uLightDir")
        val uPointPositionPower = GL.glGetUniformLocation(id, "uPointPositionPower[0]")
        val uPointColor = GL.glGetUniformLocation(id, "uPointColor[0]")
        val uTint = GL.glGetUniformLocation(id, "uTint")
        val uEmissiveBoost = GL.glGetUniformLocation(id, "uEmissiveBoost")
        val uFlash = GL.glGetUniformLocation(id, "uFlash")
        val uSpecScale = GL.glGetUniformLocation(id, "uSpecScale")
        val uShield = GL.glGetUniformLocation(id, "uShield")
        val uDecal = GL.glGetUniformLocation(id, "uDecal")
        val uUseTex = GL.glGetUniformLocation(id, "uUseTex")
        val uTex = GL.glGetUniformLocation(id, "uTex")
    }

    private data class GpuModel(val config: Model3D, val mesh: GpuMesh?, val isOverride: Boolean)

    private data class Tint(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
        fun withAlpha(alpha: Float) = copy(a = alpha.coerceIn(0f, 1f))
    }

    private val assetLoader = AndroidModel3DAssetLoader(context)
    private val latestFrame = AtomicReference<RenderSnapshot3D>()
    private val renderedFrame = AtomicReference<RenderSnapshot3D>()
    private val renderRequester = AtomicReference<(() -> Unit)?>(null)
    private val failed = AtomicBoolean()
    private val drewFrame = AtomicBoolean()
    private val meshes = IdentityHashMap<ParsedObjMesh, GpuMesh>()
    private val baseGpuMeshes = mutableMapOf<String, GpuMesh>()
    private val textures = mutableMapOf<String, Int>()
    private val models = mutableMapOf<String, GpuModel>()

    // Pre-allocated scratch buffers so onDrawFrame() makes zero matrix allocations
    private val identityArr = Mat4.identity().toFloatArray()
    private val modelArr = FloatArray(16)
    private val mvpArr = FloatArray(16)
    private val normalArr = FloatArray(9)

    // Smooth yaw tracking on GL thread
    private var ghostYawDeg: Float? = null
    private val survivorYaws = mutableMapOf<Int, Float>()

    // Cached GL pipeline state to eliminate redundant uniform & bind calls
    private var sceneProgram = 0
    private var boundVao = 0
    private var boundTexture = 0
    private var cullEnabled = false
    private var lastUseTex = -1
    private var lastShield = -1
    private var lastDecal = -1
    private var lastFlash = -1f
    private var lastEmission = -1f
    private var lastSpecScale = -1f
    private var lastAnimX = -1f
    private var lastAnimY = -1f
    private var lastAnimZ = -1f
    private var lastAnimW = -1f
    private var lastTintR = -1f
    private var maxAnisotropy = 1f
    private var lastTintG = -1f
    private var lastTintB = -1f
    private var lastTintA = -1f

    private lateinit var scene: Program
    private lateinit var corridor: GpuMesh
    private lateinit var floors: GpuMesh
    private lateinit var walls: GpuMesh
    private lateinit var wallCaps: GpuMesh
    private lateinit var altarDecal: GpuMesh
    private lateinit var flat: GpuMesh
    private lateinit var disc: GpuMesh
    private lateinit var ring: GpuMesh
    private lateinit var thinRing: GpuMesh
    private lateinit var dashedRing: GpuMesh
    private lateinit var squareFrame: GpuMesh
    private lateinit var dome: GpuMesh
    private lateinit var cylinder: GpuMesh
    private lateinit var sphere: GpuMesh
    private lateinit var placeholder: GpuMesh
    private lateinit var camera: CameraFrame3D

    val hasRenderedFrame: Boolean get() = drewFrame.get()

    internal fun bindRenderRequester(requester: (() -> Unit)?) {
        renderRequester.set(requester)
    }

    fun updateSnapshot(snapshot: RenderSnapshot3D) {
        latestFrame.set(snapshot)
        renderRequester.get()?.invoke()
    }

    internal fun latestSnapshot(): RenderSnapshot3D? = latestFrame.get()
    internal fun currentSnapshot(): RenderSnapshot3D? = renderedFrame.get() ?: latestFrame.get()

    internal fun reportError(error: Throwable) {
        if (failed.compareAndSet(false, true)) {
            Log.w("DormGlRenderer", "3D rendering unavailable", error)
            onRenderError(error)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = guarded {
        check(GL.glGetString(GL.GL_VERSION)?.contains("OpenGL ES 3") == true) { "OpenGL ES 3.0 context unavailable" }
        drewFrame.set(false)
        renderedFrame.set(null)
        resetGlStateCache()
        meshes.clear()
        baseGpuMeshes.clear()
        textures.clear()
        models.clear()
        survivorYaws.clear()
        ghostYawDeg = null

        scene = Program(link(DormGlShaders.sceneVertex, DormGlShaders.sceneFragment))
        GL.glUseProgram(scene.id)
        sceneProgram = scene.id
        maxAnisotropy = queryMaxAnisotropy()

        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDepthFunc(GL.GL_LEQUAL)
        GL.glEnable(GL.GL_BLEND)
        GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA)
        GL.glFrontFace(GL.GL_CCW)
        GL.glCullFace(GL.GL_BACK)
        GL.glDisable(GL.GL_CULL_FACE)
        GL.glClearColor(0.066f, 0.057f, 0.10f, 1f)

        corridor = upload(geometry.corridor)
        floors = upload(geometry.roomFloors)
        walls = upload(geometry.walls)
        wallCaps = upload(geometry.wallCaps)
        altarDecal = upload(geometry.altarDecal)
        flat = upload(DormSceneMeshBuilder.horizontalRectangle())
        disc = upload(DormSceneMeshBuilder.disc())
        ring = upload(DormSceneMeshBuilder.ring())
        thinRing = upload(DormSceneMeshBuilder.ring(innerRadius = 0.975f))
        dashedRing = upload(DormSceneMeshBuilder.ring(innerRadius = 0.976f, dashed = true, segments = 128))
        squareFrame = upload(DormSceneMeshBuilder.squareFrame())
        dome = upload(DormSceneMeshBuilder.shieldDome())
        cylinder = upload(DormSceneMeshBuilder.cylinder())
        sphere = upload(DormSceneMeshBuilder.sphere())
        placeholder = upload(DormSceneMeshBuilder.placeholder())

        val registry = assetLoader.loadRegistry()
        for ((key, path) in registry.manifest.textures) {
            textures[key] = assetLoader.loadTexture(path)?.let { uploadTexture(it, path, key != "altar_rune") } ?: 0
        }
        for (key in registry.manifest.baseMeshes.keys) {
            baseGpuMeshes[key] = upload(registry.baseMesh(key))
        }
        for (key in registry.manifest.models.keys) {
            val model = registry.resolve(key)
            models[key] = GpuModel(model.config, model.mesh?.let(::upload), model.isOverride)
        }
        checkGl("initializing dorm scene")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = guarded {
        GL.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) = guarded {
        GL.glDepthMask(true)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        val snapshot = latestFrame.get() ?: return@guarded
        camera = snapshot.camera
        configureLights(snapshot)
        drawMap(snapshot)
        drawAltar(snapshot)
        drawGroundMarks(snapshot)
        setCullFace(true)
        for (room in snapshot.rooms) {
            if (!camera.frustum.isSphereVisible(room.center, 5.8f)) continue
            drawBed(room.bed, snapshot.time)
            drawDoor(room.door, snapshot.time)
            for (building in room.buildings) drawBuilding(building)
        }
        drawCharacters(snapshot)
        setCullFace(false)
        GL.glDepthMask(false)
        drawEffects(snapshot)
        GL.glDepthMask(true)
        if (boundVao != 0) {
            GL.glBindVertexArray(0)
            boundVao = 0
        }
        renderedFrame.set(snapshot)
        if (!drewFrame.get()) {
            drewFrame.set(true)
        }
    }

    private fun resetGlStateCache() {
        sceneProgram = 0
        boundVao = 0
        boundTexture = 0
        cullEnabled = false
        lastUseTex = -1
        lastShield = -1
        lastDecal = -1
        lastFlash = -1f
        lastEmission = -1f
        lastSpecScale = -1f
        lastAnimX = -1f
        lastAnimY = -1f
        lastAnimZ = -1f
        lastAnimW = -1f
        lastTintR = -1f
        lastTintG = -1f
        lastTintB = -1f
        lastTintA = -1f
    }

    private fun setCullFace(enabled: Boolean) {
        if (cullEnabled != enabled) {
            if (enabled) GL.glEnable(GL.GL_CULL_FACE) else GL.glDisable(GL.GL_CULL_FACE)
            cullEnabled = enabled
        }
    }

    private inline fun guarded(block: () -> Unit) {
        if (failed.get()) return
        try {
            block()
        } catch (error: Exception) {
            reportError(error)
        } catch (error: LinkageError) {
            reportError(error)
        }
    }

    private fun configureLights(snapshot: RenderSnapshot3D) {
        if (sceneProgram != scene.id) {
            GL.glUseProgram(scene.id)
            sceneProgram = scene.id
        }
        val g = snapshot.ghost
        val shield = snapshot.rooms.firstOrNull { it.door.shield > 0f }?.door?.center
        val arc = snapshot.effects.firstOrNull { it.type == VisualEffectType.TESLA_ARC }
        val cyan = shield ?: arc?.target ?: Vec3.ZERO
        val room = snapshot.rooms.firstOrNull { it.isPlayerRoom }?.center
        val altarPower = 1.35f + sin(snapshot.time * 3f) * 0.21f
        val pointPositions = floatArrayOf(
            snapshot.altar.x, 0.95f, snapshot.altar.z, altarPower,
            g.position.x, 0.88f, g.position.z, if (g.raging) 2.3f else if (g.visible) 0.7f else 0f,
            cyan.x, 0.9f, cyan.z, if (shield != null || arc != null) 2.0f else 0f,
            room?.x ?: 0f, 1.7f, room?.z ?: 0f, if (room == null) 0f else 1.25f
        )
        GL.glUniform3f(scene.uCameraPos, camera.eye.x, camera.eye.y, camera.eye.z)
        GL.glUniform3f(scene.uLightDir, -0.38f, 0.83f, 0.408f)
        GL.glUniform4fv(scene.uPointPositionPower, 4, pointPositions, 0)
        GL.glUniform3fv(scene.uPointColor, 4, POINT_COLORS, 0)
    }

    private fun drawMap(snapshot: RenderSnapshot3D) {
        setCullFace(false)
        val corridorTex = textures["corridor"] ?: 0
        drawMesh(corridor, tint = if (corridorTex != 0) WHITE else Tint(0.16f, 0.15f, 0.23f), texture = corridorTex)
        val wood = textures["room_wood"] ?: 0
        val woodColor = if (wood != 0) WHITE else Tint(0.25f, 0.18f, 0.15f)
        val ownedId = snapshot.rooms.firstOrNull { it.isPlayerRoom }?.id
        val ownerRange = geometry.roomFloorBatches.firstOrNull { it.roomId == ownedId }?.range
        if (ownerRange == null) {
            drawMesh(floors, tint = woodColor, texture = wood)
        } else {
            val after = ownerRange.firstVertex + ownerRange.vertexCount
            drawMesh(floors, tint = woodColor, texture = wood, range = MeshRange3D(0, ownerRange.firstVertex))
            drawMesh(floors, tint = Tint(woodColor.r * 0.92f, woodColor.g * 1.10f, woodColor.b * 0.94f), texture = wood, range = ownerRange)
            drawMesh(floors, tint = woodColor, texture = wood, range = MeshRange3D(after, floors.count - after))
        }
        val brick = textures["dorm_wall"] ?: 0
        drawMesh(walls, tint = if (brick != 0) WHITE else Tint(0.27f, 0.25f, 0.36f), texture = brick)
        drawMesh(wallCaps)
    }

    private fun drawAltar(snapshot: RenderSnapshot3D) {
        if (!camera.frustum.isSphereVisible(snapshot.altar, 1.8f)) return
        val model = model("altar")
        val rune = textures["altar_rune"] ?: 0
        if (rune != 0) {
            drawMesh(altarDecal, texture = rune, emission = 0.45f + 0.12f * sin(snapshot.time * 3f), decal = true)
        } else {
            drawMeshAt(ring, snapshot.altar + Vec3.UP * 0.013f, 1.1f, 1f, 1.1f, 0f, Tint(1f, 0.10f, 0.32f), emission = 0.5f)
        }
        setCullFace(true)
        val mesh = model.mesh ?: placeholder
        val scale = model.config.scale
        val position = snapshot.altar + Vec3.UP * model.config.heightOffset
        if (model.isOverride || mesh.altarCrystalRanges.isEmpty()) {
            drawMeshAt(mesh, position, scale, scale, scale)
            setCullFace(false)
            return
        }
        val cy = position.y + 0.03f + sin(snapshot.time * 2.4f) * 0.052f
        val crystalYaw = snapshot.time * 18f
        for (range in mesh.altarBaseRanges) {
            drawMeshTransformed(mesh, position.x, position.y, position.z, scale, scale, scale, 0f, range = range)
        }
        for (range in mesh.altarCrystalRanges) {
            drawMeshTransformed(mesh, position.x, cy, position.z, scale, scale, scale, crystalYaw, range = range)
        }
        setCullFace(false)
    }

    private fun drawGroundMarks(snapshot: RenderSnapshot3D) {
        GL.glDepthMask(false)
        val pulse = 0.58f + sin(snapshot.time * 4.4f) * 0.12f
        val activeRoom = snapshot.rooms.firstOrNull { it.isPlayerRoom }
        for (tile in activeRoom?.buildableTiles.orEmpty()) {
            drawMeshAt(squareFrame, tile.center3D(0.019f), tint = GREEN.withAlpha(pulse), emission = 0.14f)
        }
        snapshot.rooms.firstOrNull { it.isWatchedRoom }?.let {
            drawMeshAt(ring, it.bed.tile.center3D(0.019f), 0.61f, 1f, 0.61f, 0f, CYAN, emission = 0.35f)
        }
        snapshot.selectedTile?.let {
            drawMeshAt(flat, it.center3D(0.021f), 0.98f, 1f, 0.98f, 0f, GOLD.withAlpha(0.18f))
            drawMeshAt(squareFrame, it.center3D(0.022f), tint = GOLD, emission = 0.35f)
        }
        snapshot.previewRange?.let {
            val at = it.tile.center3D(0.024f)
            drawMeshAt(disc, at, it.radius, 1f, it.radius, 0f, CYAN.withAlpha(0.10f))
            drawMeshAt(dashedRing, at, it.radius, 1f, it.radius, 0f, CYAN.withAlpha(0.75f), emission = 0.32f)
        }
        for (person in snapshot.survivors) {
            if (!camera.frustum.isSphereVisible(person.position, 1.0f)) continue
            contactShadow(person.position, 0.31f)
            val color = if (person.isPlayer) Tint(0.68f, 1f, 0.92f) else tint(person.color).withAlpha(0.45f)
            groundRing(person.position, if (person.isPlayer) 0.47f else 0.31f, color)
        }
        val ghost = snapshot.ghost
        if (ghost.visible && camera.frustum.isSphereVisible(ghost.position, 1.5f)) {
            contactShadow(ghost.position, 0.54f)
            val color = when {
                ghost.raging -> Tint(1f, 0.18f, 0.46f)
                ghost.frosted -> CYAN
                ghost.stunned || ghost.rooted -> GOLD
                else -> Tint(0.72f, 0.32f, 1f)
            }
            groundRing(ghost.position, 0.57f * ghost.visualScale, color)
            if (ghost.raging || ghost.stunned || ghost.rooted) groundRing(ghost.position, 0.76f, color.withAlpha(pulse))
        }
        GL.glDepthMask(true)
    }

    private fun contactShadow(at: Vec3, radius: Float) {
        val y = at.y + 0.017f
        drawMeshTransformed(disc, at.x, y, at.z, radius * 1.26f, 1f, radius, 0f, Tint(0.015f, 0.01f, 0.027f, 0.28f))
        drawMeshTransformed(disc, at.x, y, at.z, radius, 1f, radius * 0.72f, 0f, Tint(0.015f, 0.01f, 0.027f, 0.27f))
    }

    private fun groundRing(at: Vec3, radius: Float, tint: Tint) {
        drawMeshTransformed(ring, at.x, at.y + 0.029f, at.z, radius, 1f, radius, 0f, tint, emission = 0.36f)
    }

    private fun drawBed(bed: BedSnapshot3D, time: Float) {
        val position = bed.tile.center3D()
        if (!camera.frustum.isSphereVisible(position, 1.3f)) return
        val model = model("bed")
        val scale = model.config.scale
        drawMeshTransformed(
            model.mesh ?: placeholder,
            position.x, position.y + model.config.heightOffset, position.z,
            scale, scale, scale, 0f
        )
        val avatar = bed.sleepingAvatar ?: return
        if (model.isOverride) return
        val sleeperMesh = baseGpuMeshes["sleeper_${avatar.coerceIn(0, 2)}"] ?: return
        val blanketTint = tint(bed.blanketColor ?: 0xFF4ADE80L)
        if (sleeperMesh.sleeperBlanketRanges.isEmpty()) {
            val sleeperTint = if (sleeperMesh.albedo != 0) WHITE else blanketTint
            val breath = sin(time * 2.0f + bed.tile.x * 1.7f + bed.tile.y * 0.9f) * 0.045f
            val breathScaleY = scale * (1f + breath)
            val anchorOffset = -0.33f * scale * breath
            drawMeshTransformed(
                sleeperMesh,
                position.x, position.y + model.config.heightOffset + anchorOffset, position.z,
                scale, breathScaleY, scale, 0f, sleeperTint,
                specScale = if (sleeperMesh.albedo != 0) 0.28f else 1f
            )
            return
        }
        for (range in sleeperMesh.sleeperBodyRanges) {
            drawMeshTransformed(sleeperMesh, position.x, position.y, position.z, scale, scale, scale, 0f, WHITE, range = range)
        }
        for (range in sleeperMesh.sleeperBlanketRanges) {
            drawMeshTransformed(sleeperMesh, position.x, position.y, position.z, scale, scale, scale, 0f, blanketTint, range = range)
        }
    }

    private fun drawDoor(door: DoorSnapshot3D, time: Float) {
        if (!camera.frustum.isSphereVisible(door.center, 1.4f)) return
        val model = model(if (door.level < 4) "door_wood" else "door_iron")
        val config = model.config
        val pose = door.pose(time)
        val scale = config.scale
        val mesh = model.mesh ?: placeholder
        val flash = (door.hitFlash * 2.5f).coerceIn(0f, 0.36f)
        val hitTint = Tint(1f, 1f - flash * 0.72f, 1f - flash * 0.62f)
        if (model.isOverride || (mesh.doorFrameRanges.isEmpty() && mesh.doorSlabRanges.isEmpty())) {
            if (!door.broken) {
                drawMeshTransformed(
                    mesh, pose.slabCenter.x, pose.slabCenter.y + config.heightOffset, pose.slabCenter.z,
                    scale, scale, scale, pose.slabYaw, hitTint, flash = flash
                )
            }
            return
        }

        for (range in mesh.doorFrameRanges) {
            drawMeshTransformed(
                mesh, pose.frameCenter.x, pose.frameCenter.y, pose.frameCenter.z,
                scale, scale, scale, pose.frameYaw, hitTint, flash = flash, range = range
            )
        }
        if (!door.broken) {
            for (range in mesh.doorSlabRanges) {
                drawMeshTransformed(
                    mesh, pose.slabCenter.x, pose.slabCenter.y, pose.slabCenter.z,
                    scale, scale, scale, pose.slabYaw, hitTint, flash = flash, range = range
                )
            }
        }
    }

    private fun drawBuilding(building: BuildingSnapshot3D) {
        val at = building.tile.center3D()
        if (!camera.frustum.isSphereVisible(at, 1.3f)) return
        val key = buildingModelKeys[building.type] ?: return
        val model = model(key)
        val config = model.config
        val dim = if (building.disabled) Tint(0.43f, 0.48f, 0.57f) else WHITE
        val scale = config.scale
        val mesh = model.mesh ?: placeholder
        // Exported cannons aim along +Z; angleRad is atan2(dz, dx), so yaw = 90 - deg(angleRad)
        val aimYaw = if (config.rotatesToTarget) 90f - building.angleRad / DEG_TO_RAD else 0f

        if (model.isOverride || !config.rotatesToTarget || mesh.rotatingHeadRanges.isEmpty()) {
            drawMeshTransformed(mesh, at.x, at.y + config.heightOffset, at.z, scale, scale, scale, aimYaw, dim)
            return
        }

        for (range in mesh.staticBaseRanges) {
            drawMeshTransformed(mesh, at.x, at.y + config.heightOffset, at.z, scale, scale, scale, 0f, dim, range = range)
        }
        val recoil = building.fireRecoil
        val aimRad = aimYaw * DEG_TO_RAD
        val recoilX = -sin(aimRad) * recoil * 0.09f
        val recoilZ = -cos(aimRad) * recoil * 0.09f
        val headScaleX = scale * (1f + recoil * 0.04f)
        val headScaleZ = scale * (1f - recoil * 0.06f)
        for (range in mesh.rotatingHeadRanges) {
            drawMeshTransformed(
                mesh,
                at.x + recoilX, at.y + config.heightOffset, at.z + recoilZ,
                headScaleX, scale, headScaleZ, aimYaw, dim, range = range
            )
        }
    }

    private fun drawCharacters(snapshot: RenderSnapshot3D) {
        for (person in snapshot.survivors) {
            if (!camera.frustum.isSphereVisible(person.position, 1.2f)) continue
            val model = model("survivor_${person.avatar.coerceIn(0, 2)}")
            val config = model.config
            val scale = config.scale
            val yaw = smoothAngle(survivorYaws[person.id], person.facingYawDeg, 0.25f)
            survivorYaws[person.id] = yaw
            val blend = person.walkBlend.coerceIn(0f, 1f)
            val bounce = kotlin.math.abs(sin(person.walkPhase)) * blend * 0.065f
            val pitch = 11f * blend
            val roll = sin(person.walkPhase) * 5.0f * blend
            val idleBreath = 1f + sin(snapshot.time * 2.4f + person.id) * 0.018f
            val mesh = model.mesh ?: placeholder
            drawMeshTransformed(
                mesh,
                person.position.x, person.position.y + config.heightOffset + bounce, person.position.z,
                scale, scale * idleBreath, scale, yaw,
                pitchDeg = pitch, rollDeg = roll,
                specScale = if (mesh.albedo != 0) 0.28f else 1f,
                animX = person.walkPhase, animY = blend, animZ = 0f, animW = 1f
            )
        }
        val ghost = snapshot.ghost
        if (ghost.visible && camera.frustum.isSphereVisible(ghost.position, 1.8f)) {
            val model = model("ghost")
            val config = model.config
            val scale = config.scale * ghost.visualScale
            val yaw = smoothAngle(ghostYawDeg, ghost.facingYawDeg, 0.25f)
            ghostYawDeg = yaw
            val shade = when {
                ghost.raging -> Tint(1.20f, 0.74f, 0.80f)
                ghost.frosted -> Tint(0.75f, 0.93f, 1.16f)
                else -> WHITE
            }
            val flash = (ghost.hitFlash * 2.4f).coerceIn(0f, 0.36f)
            val moveBlend = if (ghost.isMoving) 1f else 0f
            val lunge = ghost.attackLunge.coerceIn(0f, 1f)
            val yawRad = yaw * DEG_TO_RAD
            val lungeX = sin(yawRad) * (lunge * 0.04f)
            val lungeZ = cos(yawRad) * (lunge * 0.04f)
            val pitch = 14f * moveBlend + 13f * lunge
            val roll = sin(ghost.animPhase * 0.85f) * (6f + 4f * moveBlend)
            drawMeshTransformed(
                model.mesh ?: placeholder,
                ghost.position.x + lungeX,
                ghost.position.y + config.heightOffset + ghost.hover,
                ghost.position.z + lungeZ,
                scale, scale, scale, yaw, shade, flash = flash,
                pitchDeg = pitch, rollDeg = roll,
                specScale = 0.12f,
                animX = ghost.animPhase, animY = moveBlend, animZ = lunge, animW = 2f
            )
        }
    }

    private fun drawEffects(snapshot: RenderSnapshot3D) {
        for (room in snapshot.rooms) {
            val door = room.door
            if (door.shield <= 0f || door.broken) continue
            if (!camera.frustum.isSphereVisible(door.center, 1.6f)) continue
            val pulse = 0.44f + 0.10f * sin(snapshot.time * 10f)
            drawMeshAt(dome, door.center + Vec3.UP * 0.026f, 0.83f, 1.26f, 0.83f, 0f, CYAN.withAlpha(pulse), emission = 0.45f, shield = true)
            groundRing(door.center, 0.84f, CYAN.withAlpha(0.82f))
        }
        for (p in snapshot.projectiles) {
            if (!camera.frustum.isSphereVisible(p.position, 1.0f)) continue
            val shade = when {
                p.frost -> CYAN
                p.talisman -> GOLD
                p.net -> GREEN
                else -> tint(p.color)
            }
            val radius = (p.radius * 0.56f).coerceIn(0.028f, 0.15f)
            val delta = p.position - p.from
            val trail = p.position - delta.normalized() * minOf(delta.length(), if (p.frost) 0.72f else 0.52f)
            beam(trail, p.position, radius * 0.33f, shade.withAlpha(0.68f))
            drawMeshAt(sphere, p.position, radius, radius, radius, 0f, shade, emission = 1.2f)
            drawMeshAt(sphere, p.position, radius * 1.55f, radius * 1.55f, radius * 1.55f, 0f, shade.withAlpha(0.23f), emission = 0.6f)
        }
        for (effect in snapshot.effects) drawEffect(effect, snapshot.time)
    }

    private fun drawEffect(effect: EffectSnapshot3D, time: Float) {
        val life = effect.remaining
        if (life <= 0f) return
        val p = effect.position
        if (!camera.frustum.isSphereVisible(p, effect.radius + 1.5f)) return
        val color = tint(effect.color)
        val translucent = color.withAlpha(life * 0.88f)
        val radius = effect.radius * (1.12f - life * 0.59f)
        when (effect.type) {
            VisualEffectType.REPAIR_BEAM, VisualEffectType.TESLA_ARC -> {
                val start = p + Vec3.UP * 0.42f
                val end = effect.target + Vec3.UP * 0.73f
                if (effect.type == VisualEffectType.REPAIR_BEAM) {
                    beam(start, end, 0.033f, translucent)
                    beam(start, end, 0.068f, color.withAlpha(life * 0.24f))
                } else {
                    val delta = end - start
                    val side = delta.cross(Vec3.UP).normalized()
                    var previous = start
                    for (i in 1..6) {
                        val offset = if (i == 6) 0f else sin(time * 53f + i * 4.1f + effect.id) * 0.17f
                        val next = start + delta * (i / 6f) + side * offset + Vec3.UP * (offset * 0.7f)
                        beam(previous, next, 0.048f, color.withAlpha(life * 0.30f))
                        beam(previous, next, 0.023f, Tint(0.74f, 0.98f, 1f, life))
                        previous = next
                    }
                }
            }
            VisualEffectType.SHOCK_WAVE, VisualEffectType.LEVEL_UP_RING, VisualEffectType.MINE_BLAST,
            VisualEffectType.HOLY_HEAL, VisualEffectType.SHIELD_BURST -> {
                val height = if (effect.type == VisualEffectType.LEVEL_UP_RING || effect.type == VisualEffectType.HOLY_HEAL) {
                    0.08f + (1f - life) * 0.45f
                } else 0.042f
                drawMeshTransformed(thinRing, p.x, height, p.z, radius, 1f, radius, 0f, translucent, emission = 0.85f)
                val inner = radius * 0.73f
                drawMeshTransformed(thinRing, p.x, height + 0.015f, p.z, inner, 1f, inner, 0f, color.withAlpha(life * 0.53f), emission = 0.45f)
                if (effect.type == VisualEffectType.MINE_BLAST) {
                    drawMeshAt(dome, p, radius, radius * 0.55f, radius, 0f, color.withAlpha(life * 0.20f), emission = 0.9f)
                }
            }
            VisualEffectType.GUILLOTINE_SLASH, VisualEffectType.GHOST_CLAW_SLASH, VisualEffectType.HIT_SPARK -> {
                val center = p + Vec3.UP * 0.73f
                val width = radius.coerceAtMost(1.2f)
                for (direction in listOf(-1f, 1f)) {
                    val blade = Vec3(width * direction, width * 0.70f, width * 0.32f)
                    beam(center - blade, center + blade, if (effect.type == VisualEffectType.HIT_SPARK) 0.019f else 0.065f, translucent)
                }
            }
            VisualEffectType.TRAP_NET -> {
                val extent = effect.radius * 0.65f
                groundRing(p, extent, translucent)
                val height = 0.21f
                for (i in -1..1) {
                    val offset = i * extent * 0.43f
                    beam(p + Vec3(-extent * 0.8f, height, offset), p + Vec3(extent * 0.8f, height, offset), 0.016f, translucent)
                    beam(p + Vec3(offset, height, -extent * 0.8f), p + Vec3(offset, height, extent * 0.8f), 0.016f, translucent)
                }
            }
            VisualEffectType.TALISMAN_CHARM -> {
                groundRing(p, radius, translucent)
                drawMeshTransformed(squareFrame, p.x, 0.42f, p.z, radius, 1f, radius, time * 90f, translucent, emission = 0.7f)
            }
            VisualEffectType.FOOTSTEP_DUST -> {
                val spread = p + Vec3(sin(effect.id.toFloat()) * 0.14f, 0.045f + (1f - life) * 0.15f, cos(effect.id.toFloat()) * 0.12f)
                val puff = radius * 1.25f
                drawMeshAt(sphere, spread, puff, puff * 0.40f, puff, 0f, color.withAlpha(life * 0.50f))
            }
        }
    }

    private fun beam(from: Vec3, to: Vec3, width: Float, tint: Tint) {
        val delta = to - from
        val length = delta.length()
        if (!length.isFinite() || length < 0.001f) return
        val y = delta * (1f / length)
        val reference = if (kotlin.math.abs(y.y) < 0.93f) Vec3.UP else Vec3(1f, 0f, 0f)
        val x = reference.cross(y).normalized()
        val z = x.cross(y)
        val pose = Mat4.translate(from.x, from.y, from.z) * Mat4.basis(x, y, z) * Mat4.scale(width, length, width)
        drawMeshMat4(cylinder, pose.rawElements(), tint, emission = 1.15f)
    }

    private fun drawMeshAt(
        mesh: GpuMesh, at: Vec3, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f, yaw: Float = 0f,
        tint: Tint = WHITE, texture: Int = 0, emission: Float = 0f, flash: Float = 0f,
        range: MeshRange3D = MeshRange3D(0, mesh.count), shield: Boolean = false, decal: Boolean = false
    ) = drawMeshTransformed(mesh, at.x, at.y, at.z, sx, sy, sz, yaw, tint, texture, emission, flash, range, shield, decal)

    private fun drawMeshTransformed(
        mesh: GpuMesh, tx: Float, ty: Float, tz: Float,
        sx: Float, sy: Float, sz: Float, yawDeg: Float,
        tint: Tint = WHITE, texture: Int = 0, emission: Float = 0f, flash: Float = 0f,
        range: MeshRange3D = MeshRange3D(0, mesh.count), shield: Boolean = false, decal: Boolean = false,
        specScale: Float = 1f, pitchDeg: Float = 0f, rollDeg: Float = 0f,
        animX: Float = 0f, animY: Float = 0f, animZ: Float = 0f, animW: Float = 0f
    ) {
        if (range.vertexCount == 0) return
        Mat4.writeTransformPose(tx, ty, tz, sx, sy, sz, yawDeg, pitchDeg, rollDeg, modelArr)
        drawMeshMat4(mesh, modelArr, tint, texture, emission, flash, range, shield, decal, specScale, animX, animY, animZ, animW)
    }

    private fun drawMesh(
        mesh: GpuMesh, tint: Tint = WHITE, texture: Int = 0, emission: Float = 0f,
        range: MeshRange3D = MeshRange3D(0, mesh.count), shield: Boolean = false, decal: Boolean = false
    ) {
        if (range.vertexCount == 0) return
        drawMeshMat4(mesh, identityArr, tint, texture, emission, 0f, range, shield, decal)
    }

    private fun drawMeshMat4(
        mesh: GpuMesh, model16: FloatArray, tint: Tint = WHITE, texture: Int = 0,
        emission: Float = 0f, flash: Float = 0f,
        range: MeshRange3D = MeshRange3D(0, mesh.count), shield: Boolean = false, decal: Boolean = false,
        specScale: Float = 1f,
        animX: Float = 0f, animY: Float = 0f, animZ: Float = 0f, animW: Float = 0f
    ) {
        if (range.vertexCount == 0) return
        Mat4.writeMultiply(camera.viewProjection, model16, mvpArr)
        Mat4.writeNormalMat3(model16, normalArr)

        GL.glUniformMatrix4fv(scene.uMvp, 1, false, mvpArr, 0)
        GL.glUniformMatrix4fv(scene.uModel, 1, false, model16, 0)
        GL.glUniformMatrix3fv(scene.uNormalMat, 1, false, normalArr, 0)

        if (tint.r != lastTintR || tint.g != lastTintG || tint.b != lastTintB || tint.a != lastTintA) {
            GL.glUniform4f(scene.uTint, tint.r, tint.g, tint.b, tint.a)
            lastTintR = tint.r; lastTintG = tint.g; lastTintB = tint.b; lastTintA = tint.a
        }
        if (emission != lastEmission) {
            GL.glUniform1f(scene.uEmissiveBoost, emission)
            lastEmission = emission
        }
        if (flash != lastFlash) {
            GL.glUniform1f(scene.uFlash, flash)
            lastFlash = flash
        }
        if (specScale != lastSpecScale) {
            GL.glUniform1f(scene.uSpecScale, specScale)
            lastSpecScale = specScale
        }
        if (animX != lastAnimX || animY != lastAnimY || animZ != lastAnimZ || animW != lastAnimW) {
            GL.glUniform4f(scene.uAnimParams, animX, animY, animZ, animW)
            lastAnimX = animX; lastAnimY = animY; lastAnimZ = animZ; lastAnimW = animW
        }
        val shieldInt = if (shield) 1 else 0
        if (shieldInt != lastShield) {
            GL.glUniform1i(scene.uShield, shieldInt)
            lastShield = shieldInt
        }
        val decalInt = if (decal) 1 else 0
        if (decalInt != lastDecal) {
            GL.glUniform1i(scene.uDecal, decalInt)
            lastDecal = decalInt
        }
        val textureId = if (texture != 0) texture else mesh.albedo
        val useTexInt = if (textureId != 0) 1 else 0
        if (useTexInt != lastUseTex) {
            GL.glUniform1i(scene.uUseTex, useTexInt)
            lastUseTex = useTexInt
        }
        if (textureId != 0 && textureId != boundTexture) {
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, textureId)
            GL.glUniform1i(scene.uTex, 0)
            boundTexture = textureId
        }
        if (mesh.vao != boundVao) {
            GL.glBindVertexArray(mesh.vao)
            boundVao = mesh.vao
        }
        GL.glDrawArrays(GL.GL_TRIANGLES, range.firstVertex, range.vertexCount)
    }

    private fun model(key: String): GpuModel = models.getOrPut(key) {
        GpuModel(Model3D(key, key, "", RenderMode3D.OBJ, null, null, null, 1f, 0f, false), placeholder, false)
    }

    private fun upload(mesh: ParsedObjMesh): GpuMesh = meshes.getOrPut(mesh) {
        val ids = IntArray(2)
        GL.glGenVertexArrays(1, ids, 0)
        GL.glGenBuffers(1, ids, 1)
        check(ids.all { it != 0 }) { "Cannot allocate a mesh buffer" }
        GL.glBindVertexArray(ids[0])
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, ids[1])
        val byteSize = mesh.vertices.size * Float.SIZE_BYTES
        val buffer = ByteBuffer.allocateDirect(byteSize).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(mesh.vertices).position(0)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, byteSize, buffer, GL.GL_STATIC_DRAW)
        val stride = ParsedObjMesh.FLOATS_PER_VERTEX * Float.SIZE_BYTES
        val sizes = intArrayOf(3, 3, 2, 4, 1)
        var offset = 0
        for ((index, size) in sizes.withIndex()) {
            GL.glEnableVertexAttribArray(index)
            GL.glVertexAttribPointer(index, size, GL.GL_FLOAT, false, stride, offset)
            offset += size * Float.SIZE_BYTES
        }
        GL.glBindVertexArray(0)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, 0)
        val albedo = mesh.albedo?.let { name ->
            val path = "models/$name"
            assetLoader.loadTexture(path)?.let { uploadTexture(it, path, false) }
        } ?: 0
        GpuMesh(ids[0], mesh.vertexCount, albedo, mesh.materialRanges)
    }

    private fun uploadTexture(bitmap: Bitmap, name: String, repeat: Boolean): Int {
        val ids = IntArray(1)
        try {
            GL.glGenTextures(1, ids, 0)
            check(ids[0] != 0) { "Cannot allocate 3D texture" }
            GL.glBindTexture(GL.GL_TEXTURE_2D, ids[0])
            val wrap = if (repeat) GL.GL_REPEAT else GL.GL_CLAMP_TO_EDGE
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, wrap)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, wrap)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            if (maxAnisotropy > 1f) {
                GL.glTexParameterf(GL.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAnisotropy)
            }
            GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
            GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
            checkGl("uploading $name")
            return ids[0]
        } catch (error: RuntimeException) {
            if (ids[0] != 0) GL.glDeleteTextures(1, ids, 0)
            Log.w("DormGlAssets", "Cannot upload texture $name", error)
            return 0
        } finally {
            bitmap.recycle()
        }
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GL.glCreateShader(type)
        check(shader != 0) { "Cannot allocate GLSL shader" }
        GL.glShaderSource(shader, source)
        GL.glCompileShader(shader)
        val result = IntArray(1)
        GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, result, 0)
        if (result[0] == 0) {
            val message = GL.glGetShaderInfoLog(shader)
            GL.glDeleteShader(shader)
            error("GLSL compile: $message")
        }
        return shader
    }

    private fun link(vertex: String, fragment: String): Int {
        val vs = compile(GL.GL_VERTEX_SHADER, vertex)
        try {
            val fs = compile(GL.GL_FRAGMENT_SHADER, fragment)
            try {
                val program = GL.glCreateProgram()
                check(program != 0) { "Cannot allocate GLSL program" }
                GL.glAttachShader(program, vs)
                GL.glAttachShader(program, fs)
                GL.glLinkProgram(program)
                val result = IntArray(1)
                GL.glGetProgramiv(program, GL.GL_LINK_STATUS, result, 0)
                if (result[0] == 0) {
                    val message = GL.glGetProgramInfoLog(program)
                    GL.glDeleteProgram(program)
                    error("GLSL link: $message")
                }
                return program
            } finally {
                GL.glDeleteShader(fs)
            }
        } finally {
            GL.glDeleteShader(vs)
        }
    }

    private fun checkGl(action: String) {
        val error = GL.glGetError()
        check(error == GL.GL_NO_ERROR) { "OpenGL error 0x${error.toString(16)} while $action" }
    }

    private fun smoothAngle(current: Float?, target: Float, alpha: Float): Float {
        if (current == null || !current.isFinite()) return target
        val delta = ((target - current + 540f) % 360f) - 180f
        return ((current + delta * alpha) % 360f + 360f) % 360f
    }

    private fun tint(argb: Long) = Tint(
        ((argb shr 16) and 255).toFloat() / 255f,
        ((argb shr 8) and 255).toFloat() / 255f,
        (argb and 255).toFloat() / 255f
    )

    private fun queryMaxAnisotropy(): Float {
        val count = IntArray(1)
        GL.glGetIntegerv(GL.GL_NUM_EXTENSIONS, count, 0)
        var supported = false
        for (i in 0 until count[0]) {
            if (GL.glGetStringi(GL.GL_EXTENSIONS, i) == "GL_EXT_texture_filter_anisotropic") {
                supported = true
                break
            }
        }
        if (!supported) return 1f
        val value = FloatArray(1)
        GL.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, value, 0)
        return if (value[0].isFinite() && value[0] > 1f) minOf(value[0], 4f) else 1f
    }

    private companion object {
        const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
        const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF
        val WHITE = Tint(1f, 1f, 1f)
        val GREEN = Tint(0.29f, 0.87f, 0.50f)
        val CYAN = Tint(0.24f, 0.86f, 1f)
        val GOLD = Tint(1f, 0.81f, 0.26f)
        val POINT_COLORS = floatArrayOf(1f, 0.055f, 0.24f, 1f, 0.085f, 0.27f, 0.12f, 0.88f, 1f, 1f, 0.55f, 0.26f)
    }
}
