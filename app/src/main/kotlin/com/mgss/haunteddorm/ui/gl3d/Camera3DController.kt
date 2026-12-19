package com.mgss.haunteddorm.ui.gl3d

import com.mgss.haunteddorm.game.model.DoorSide
import com.mgss.haunteddorm.game.model.DoorState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.RoomState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

enum class PitchPreset(val degrees: Float, val label: String) {
    LOW_ANGLE(34f, "低镜"), TACTICAL(52f, "俯视"), HIGH_OVERVIEW(70f, "高空")
}

sealed interface WorldPick3D {
    data class Door(val roomId: Int, val tile: GridPos, val point: Vec3) : WorldPick3D
    data class Bed(val roomId: Int, val tile: GridPos, val point: Vec3) : WorldPick3D
    data class Ground(val tile: GridPos, val point: Vec3) : WorldPick3D
    data object Miss : WorldPick3D
}

data class CameraFrame3D(
    val eye: Vec3,
    val view: Mat4,
    val viewProjection: Mat4,
    val inverseViewProjection: Mat4?,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val yawDeg: Float,
    val pitchDeg: Float,
    val frustum: Frustum3D = Frustum3D.fromViewProjection(viewProjection)
) {
    fun ray(screenX: Float, screenY: Float): Ray3D? = inverseViewProjection?.let {
        Ray3D.screenToRay(screenX, screenY, viewportWidth, viewportHeight, it)
    }

    fun project(point: Vec3, width: Float = viewportWidth, height: Float = viewportHeight) =
        viewProjection.projectToScreen(point, width, height)
}

internal fun doorCenter3D(door: DoorState): Vec3 {
    val x = door.insidePos.x.toFloat()
    val z = door.insidePos.y.toFloat()
    return when (door.doorSide) {
        DoorSide.LEFT -> Vec3(x, 0f, z + 0.5f)
        DoorSide.RIGHT -> Vec3(x + 1f, 0f, z + 0.5f)
        DoorSide.TOP -> Vec3(x + 0.5f, 0f, z)
        DoorSide.BOTTOM -> Vec3(x + 0.5f, 0f, z + 1f)
    }
}

class Camera3DController(val mapWidth: Int, val mapHeight: Int) {
    var targetX = mapWidth * 0.5f
        private set
    var targetZ = mapHeight * 0.5f
        private set
    var distance = DEFAULT_DISTANCE
        private set
    var pitchDeg = TACTICAL
        private set
    var yawDeg = 0f
        private set

    var desiredDistance = DEFAULT_DISTANCE
        private set
    var desiredPitchDeg = TACTICAL
        private set
    var desiredYawDeg = 0f
        private set
    private var desiredTargetX = targetX
    private var desiredTargetZ = targetZ
    private var panVelX = 0f
    private var panVelZ = 0f

    var isFollowingPlayer = false
    var isFollowingGhost = false
    var useLowAngleFollow = true
    val pitchPreset: PitchPreset
        get() = PitchPreset.entries.minBy { abs(it.degrees - desiredPitchDeg) }

    private var width = 1080f
    private var height = 1920f
    private var transitionTarget: Pair<Float, Float>? = null
    private var cachedFrame: CameraFrame3D? = null

    fun updateViewport(viewW: Float, viewH: Float) {
        if (!validViewport(viewW, viewH) || (width == viewW && height == viewH)) return
        width = viewW
        height = viewH
        cachedFrame = null
    }

    fun frame(): CameraFrame3D {
        cachedFrame?.let { return it }
        val pitch = pitchDeg * DEG_TO_RAD
        val yaw = yawDeg * DEG_TO_RAD
        val target = Vec3(targetX, 0f, targetZ)
        val eye = target + Vec3(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch)) * distance
        val view = Mat4.lookAt(eye, target)
        val projection = Mat4.perspective(50f, width / height, 0.1f, maxOf(120f, mapWidth + mapHeight + 50f))
        val combined = projection * view
        return CameraFrame3D(eye, view, combined, combined.invert(), width, height, yawDeg, pitchDeg)
            .also { cachedFrame = it }
    }

    fun panByScreen(dxScreen: Float, dyScreen: Float) {
        if (!dxScreen.isFinite() || !dyScreen.isFinite() || (dxScreen == 0f && dyScreen == 0f)) return
        stopFollowing()
        panVelX = 0f
        panVelZ = 0f
        val (wx, wz) = screenDeltaToWorld(dxScreen, dyScreen) ?: return
        centerOnWorld(targetX + wx, targetZ + wz)
    }

    fun flingByScreen(vxScreen: Float, vyScreen: Float) {
        if (!vxScreen.isFinite() || !vyScreen.isFinite()) return
        val speedSq = vxScreen * vxScreen + vyScreen * vyScreen
        if (speedSq < 900f) return
        stopFollowing()
        // Convert pixels/sec into world tiles/sec using a small frame-step projection
        val step = 1f / 60f
        val (dx, dz) = screenDeltaToWorld(vxScreen * step, vyScreen * step) ?: return
        val maxVel = 42f
        panVelX = (dx / step).coerceIn(-maxVel, maxVel)
        panVelZ = (dz / step).coerceIn(-maxVel, maxVel)
    }

    private fun screenDeltaToWorld(dxScreen: Float, dyScreen: Float): Pair<Float, Float>? {
        val current = frame()
        val origin = current.ray(width * 0.5f, height * 0.5f)?.intersectGroundPlane() ?: return null
        val dragged = current.ray(width * 0.5f + dxScreen, height * 0.5f + dyScreen)
            ?.intersectGroundPlane() ?: return null
        val wx = origin.x - dragged.x
        val wz = origin.z - dragged.z
        return if (wx.isFinite() && wz.isFinite()) wx to wz else null
    }

    fun zoomBy(factor: Float) {
        if (!factor.isFinite() || factor <= 0f) return
        desiredDistance = (desiredDistance / factor).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
    }

    fun zoomCentered(factor: Float) = zoomBy(factor)

    fun rotateYawBy(deltaDeg: Float) {
        if (deltaDeg.isFinite()) desiredYawDeg = normalizedYaw(desiredYawDeg + deltaDeg % 360f)
    }

    fun stepRotateYaw(deltaDeg: Float) = rotateYawBy(deltaDeg)

    fun cyclePitchPreset() = setPitchPreset(PitchPreset.entries[(pitchPreset.ordinal + 1) % PitchPreset.entries.size])
    fun setPitchPreset(preset: PitchPreset) = setPitchPreset(preset.degrees)

    fun setPitchPreset(degrees: Float) {
        if (degrees.isFinite()) desiredPitchDeg = degrees.coerceIn(MIN_PITCH, MAX_PITCH)
        useLowAngleFollow = desiredPitchDeg == LOW_ANGLE
    }

    fun enterCountdownFollow(playerX: Float, playerZ: Float) {
        isFollowingGhost = false
        isFollowingPlayer = true
        useLowAngleFollow = true
        desiredPitchDeg = LOW_ANGLE
        pitchDeg = LOW_ANGLE
        desiredDistance = 11.8f
        distance = desiredDistance
        centerOnWorld(playerX, playerZ)
        cachedFrame = null
    }

    fun onPlayerEnteredBed(roomCenterX: Float, roomCenterZ: Float) {
        stopFollowing()
        setPitchPreset(TACTICAL)
        desiredDistance = DEFAULT_DISTANCE
        if (roomCenterX.isFinite() && roomCenterZ.isFinite()) transitionTarget = roomCenterX to roomCenterZ
    }

    fun jumpFromMiniMap(normX: Float, normY: Float) {
        stopFollowing()
        centerOnWorld(normX.coerceIn(0f, 1f) * mapWidth, normY.coerceIn(0f, 1f) * mapHeight)
    }

    fun centerOnWorld(wx: Float, wz: Float) {
        transitionTarget = null
        panVelX = 0f
        panVelZ = 0f
        setTarget(wx, wz)
        desiredTargetX = targetX
        desiredTargetZ = targetZ
    }

    fun smoothCenterOnWorld(wx: Float, wz: Float) {
        stopFollowing()
        panVelX = 0f
        panVelZ = 0f
        if (wx.isFinite() && wz.isFinite()) {
            desiredTargetX = wx.coerceIn(0f, mapWidth.toFloat())
            desiredTargetZ = wz.coerceIn(0f, mapHeight.toFloat())
        }
    }

    fun smoothFollowWorld(wx: Float, wz: Float, dt: Float) {
        transitionTarget = null
        panVelX = 0f
        panVelZ = 0f
        val alpha = if (dt.isFinite() && dt > 0f) 1f - exp(-14f * dt) else 0f
        setTarget(blend(targetX, wx, alpha), blend(targetZ, wz, alpha))
        desiredTargetX = targetX
        desiredTargetZ = targetZ
    }

    fun stepSmooth(dt: Float) {
        val alpha = smoothingAlpha(dt)
        if (alpha == 0f) return
        if (abs(panVelX) > 0.01f || abs(panVelZ) > 0.01f) {
            val prevX = targetX
            val prevZ = targetZ
            setTarget(prevX + panVelX * dt, prevZ + panVelZ * dt)
            desiredTargetX = targetX
            desiredTargetZ = targetZ
            val damp = exp(-7.5f * dt)
            panVelX = if (abs(targetX - prevX) < 1e-5f && abs(panVelX) > 0f) 0f else panVelX * damp
            panVelZ = if (abs(targetZ - prevZ) < 1e-5f && abs(panVelZ) > 0f) 0f else panVelZ * damp
            if (abs(panVelX) < 0.02f) panVelX = 0f
            if (abs(panVelZ) < 0.02f) panVelZ = 0f
        }
        val newDistance = blend(distance, desiredDistance, alpha).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        val newPitch = blend(pitchDeg, desiredPitchDeg, alpha).coerceIn(MIN_PITCH, MAX_PITCH)
        val delta = (desiredYawDeg - yawDeg + 540f) % 360f - 180f
        val newYaw = if (abs(delta) < 0.001f) desiredYawDeg else normalizedYaw(yawDeg + delta * alpha)
        if (newDistance != distance || newPitch != pitchDeg || newYaw != yawDeg) cachedFrame = null
        distance = newDistance
        pitchDeg = newPitch
        yawDeg = newYaw
        transitionTarget?.let { (x, z) ->
            desiredTargetX = x.coerceIn(0f, mapWidth.toFloat())
            desiredTargetZ = z.coerceIn(0f, mapHeight.toFloat())
            setTarget(blend(targetX, desiredTargetX, alpha), blend(targetZ, desiredTargetZ, alpha))
            if (targetX == desiredTargetX && targetZ == desiredTargetZ) transitionTarget = null
        } ?: run {
            if (targetX != desiredTargetX || targetZ != desiredTargetZ) {
                setTarget(blend(targetX, desiredTargetX, alpha), blend(targetZ, desiredTargetZ, alpha))
            }
        }
    }

    fun visibleGroundQuad(): List<Pair<Float, Float>> {
        val current = frame()
        return listOf(0f to 0f, width to 0f, width to height, 0f to height).map { (x, y) ->
            val point = current.ray(x, y)?.intersectGroundPlane() ?: Vec3(targetX, 0f, targetZ)
            point.x.coerceIn(0f, mapWidth.toFloat()) to point.z.coerceIn(0f, mapHeight.toFloat())
        }
    }

    fun pickWorld(screenX: Float, screenY: Float, ownedRoom: RoomState?): WorldPick3D {
        val ray = frame().ray(screenX, screenY) ?: return WorldPick3D.Miss
        if (ownedRoom != null) {
            hitDoor(ray, ownedRoom)?.let { return it }
            hitBed(ray, ownedRoom)?.let { return it }
        }
        return pickGround(ray)
    }

    /** Spectators can select the owner even when the tap hits a door or bed above the floor. */
    fun pickObservedRoom(screenX: Float, screenY: Float, rooms: List<RoomState>): Int? {
        val ray = frame().ray(screenX, screenY) ?: return null
        val ground = pickGround(ray) as? WorldPick3D.Ground
        var closest = ground?.point?.let { (it - ray.origin).length() } ?: Float.MAX_VALUE
        var roomId = ground?.let { hit -> rooms.firstOrNull { hit.tile in it.floorTiles }?.id }
        for (room in rooms) {
            val points = listOfNotNull(hitDoor(ray, room)?.point, hitBed(ray, room)?.point)
            for (wall in room.wallSegments) {
                val min = Vec3(minOf(wall.x1, wall.x2) - 0.09f, 0f, minOf(wall.y1, wall.y2) - 0.09f)
                val max = Vec3(maxOf(wall.x1, wall.x2) + 0.09f, 0.86f, maxOf(wall.y1, wall.y2) + 0.09f)
                val point = ray.intersectAabb(min, max) ?: continue
                val distance = (point - ray.origin).length()
                if (distance < closest) {
                    closest = distance
                    roomId = room.id
                }
            }
            for (point in points) {
                val distance = (point - ray.origin).length()
                if (distance < closest) {
                    closest = distance
                    roomId = room.id
                }
            }
        }
        return roomId
    }

    private fun hitDoor(ray: Ray3D, room: RoomState): WorldPick3D.Door? {
        val door = room.door
        if (door.isBroken) return null
        val center = doorCenter3D(door)
        val sideWall = door.doorSide == DoorSide.LEFT || door.doorSide == DoorSide.RIGHT
        val halfX = if (sideWall) 0.275f else 0.55f
        val halfZ = if (sideWall) 0.55f else 0.275f
        val hit = ray.intersectAabb(center - Vec3(halfX, 0f, halfZ), center + Vec3(halfX, 1.1f, halfZ))
        return hit?.let { WorldPick3D.Door(room.id, door.insidePos, it) }
    }

    private fun hitBed(ray: Ray3D, room: RoomState): WorldPick3D.Bed? {
        val bed = room.bedPos
        val min = Vec3(bed.x.toFloat(), 0f, bed.y.toFloat())
        val hit = ray.intersectAabb(min, min + Vec3(1f, 0.75f, 1f))
        return hit?.let { WorldPick3D.Bed(room.id, bed, it) }
    }

    private fun pickGround(ray: Ray3D): WorldPick3D {
        val hit = ray.intersectGroundPlane() ?: return WorldPick3D.Miss
        val tile = GridPos(floor(hit.x).toInt(), floor(hit.z).toInt())
        return if (tile.x in 0 until mapWidth && tile.y in 0 until mapHeight) {
            WorldPick3D.Ground(tile, hit)
        } else WorldPick3D.Miss
    }

    private fun stopFollowing() {
        isFollowingPlayer = false
        isFollowingGhost = false
        transitionTarget = null
    }

    private fun setTarget(x: Float, z: Float) {
        if (x.isFinite() && z.isFinite()) {
            val nextX = x.coerceIn(0f, mapWidth.toFloat())
            val nextZ = z.coerceIn(0f, mapHeight.toFloat())
            if (nextX != targetX || nextZ != targetZ) cachedFrame = null
            targetX = nextX
            targetZ = nextZ
        }
    }

    private fun blend(from: Float, to: Float, alpha: Float) =
        if (abs(to - from) < 0.0001f) to else from + (to - from) * alpha

    private fun smoothingAlpha(dt: Float) = if (dt.isFinite() && dt > 0f) 1f - exp(-9.5f * dt) else 0f
    private fun normalizedYaw(value: Float) = ((value % 360f + 360f) % 360f)

    companion object {
        const val MIN_DISTANCE = 8.5f
        const val MAX_DISTANCE = 36f
        const val DEFAULT_DISTANCE = 15.5f
        const val MIN_PITCH = 28f
        const val MAX_PITCH = 78f
        const val LOW_ANGLE = 34f
        const val TACTICAL = 52f
        const val HIGH_OVERVIEW = 70f
    }
}
