package com.mgss.haunteddorm.ui.gl3d

import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.WallSegment
import kotlin.math.cos
import kotlin.math.sin

data class RoomFloorBatch3D(val roomId: Int, val range: MeshRange3D, val isPlayerRoom: Boolean)

data class StaticMapGeometry3D(
    val corridor: ParsedObjMesh,
    val roomFloors: ParsedObjMesh,
    val roomFloorBatches: List<RoomFloorBatch3D>,
    val walls: ParsedObjMesh,
    val wallCaps: ParsedObjMesh,
    val altarDecal: ParsedObjMesh
)

object DormSceneMeshBuilder {
    private const val WALL_HEIGHT = 0.86f
    private const val WALL_HALF_WIDTH = 0.09f
    private const val WALL_CAP_HEIGHT = 0.045f
    private const val UV_TILES = 0.5f
    private const val TAU = 6.283185307f

    fun buildStaticMapGeometry(state: GameState): StaticMapGeometry3D {
        val corridor = MeshWriter()
        val floors = MeshWriter()
        val walls = MeshWriter()
        val caps = MeshWriter()
        val occupied = state.rooms.flatMapTo(hashSetOf()) { it.floorTiles }
        for (z in 0 until state.mapHeight) for (x in 0 until state.mapWidth) {
            val tile = GridPos(x, z)
            if (tile !in occupied) {
                val shade = if ((x + z) % 2 == 0) 0.92f else 1f
                writeTile(corridor, tile, MeshColor(shade, shade, shade))
            }
        }
        val playerRoomId = state.player()?.roomId
        val batches = state.rooms.map { room ->
            val start = floors.vertexCount
            for (tile in room.floorTiles) writeTile(floors, tile, MeshColor())
            val horizontalEnds = room.wallSegments.filter { it.y1 == it.y2 }
                .flatMapTo(hashSetOf()) { listOf(GridPos(it.x1, it.y1), GridPos(it.x2, it.y2)) }
            val verticalEnds = room.wallSegments.filter { it.x1 == it.x2 }
                .flatMapTo(hashSetOf()) { listOf(GridPos(it.x1, it.y1), GridPos(it.x2, it.y2)) }
            for (segment in room.wallSegments) {
                val crossingEnds = if (segment.y1 == segment.y2) verticalEnds else horizontalEnds
                writeWall(segment, crossingEnds, walls, caps)
            }
            RoomFloorBatch3D(room.id, MeshRange3D(start, floors.vertexCount - start), room.id == playerRoomId)
        }
        val spawn = state.ghostSpawnPos
        val decal = MeshWriter().apply { groundQuad(spawn.x + 0.5f, 0.012f, spawn.y + 0.5f, 1.15f, 1.15f) }
        return StaticMapGeometry3D(corridor.finish(), floors.finish(), batches, walls.finish(), caps.finish(), decal.finish())
    }

    private fun writeTile(writer: MeshWriter, tile: GridPos, color: MeshColor) {
        val x = tile.x.toFloat()
        val z = tile.y.toFloat()
        writer.quad(
            Vec3(x, 0f, z), Vec3(x + 1f, 0f, z), Vec3(x + 1f, 0f, z + 1f), Vec3(x, 0f, z + 1f),
            Vec3.UP, color, x * UV_TILES, z * UV_TILES, (x + 1f) * UV_TILES, (z + 1f) * UV_TILES
        )
    }

    private fun writeWall(segment: WallSegment, crossingEnds: Set<GridPos>, walls: MeshWriter, caps: MeshWriter) {
        var start = Vec3(segment.x1.toFloat(), 0f, segment.y1.toFloat())
        var end = Vec3(segment.x2.toFloat(), 0f, segment.y2.toFloat())
        val tangent = (end - start).normalized()
        if (tangent == Vec3.ZERO) return
        val side = tangent.cross(Vec3.UP)
        val halfWidth = side * WALL_HALF_WIDTH
        if (GridPos(segment.x1, segment.y1) in crossingEnds) start -= tangent * WALL_HALF_WIDTH
        if (GridPos(segment.x2, segment.y2) in crossingEnds) end += tangent * WALL_HALF_WIDTH
        val a = start - halfWidth
        val b = end - halfWidth
        val c = end + halfWidth
        val d = start + halfWidth
        val top = Vec3.UP * WALL_HEIGHT
        val capBase = Vec3.UP * (WALL_HEIGHT - WALL_CAP_HEIGHT)
        val brickTopV = WALL_CAP_HEIGHT / WALL_HEIGHT
        val wallU = (end - start).length()
        val capColor = MeshColor(0.30f, 0.28f, 0.39f)

        walls.quad(a + capBase, b + capBase, b, a, side * -1f, v0 = brickTopV, u1 = wallU)
        walls.quad(c + capBase, d + capBase, d, c, side, v0 = brickTopV, u1 = wallU)
        walls.quad(b + capBase, c + capBase, c, b, tangent, v0 = brickTopV, u1 = WALL_HALF_WIDTH * 2f)
        walls.quad(d + capBase, a + capBase, a, d, tangent * -1f, v0 = brickTopV, u1 = WALL_HALF_WIDTH * 2f)
        caps.quad(a + top, b + top, c + top, d + top, Vec3.UP, capColor)
        caps.quad(a + top, b + top, b + capBase, a + capBase, side * -1f, capColor)
        caps.quad(c + top, d + top, d + capBase, c + capBase, side, capColor)
        caps.quad(b + top, c + top, c + capBase, b + capBase, tangent, capColor)
        caps.quad(d + top, a + top, a + capBase, d + capBase, tangent * -1f, capColor)
    }

    fun standee(u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f) = MeshWriter().apply {
        quad(
            Vec3(-0.5f, 1f, 0f), Vec3(0.5f, 1f, 0f), Vec3(0.5f, 0f, 0f), Vec3(-0.5f, 0f, 0f),
            Vec3(0f, 0f, 1f), u0 = u0, v0 = v0, u1 = u1, v1 = v1
        )
    }.finish()

    fun horizontalRectangle(u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f) = MeshWriter().apply {
        groundQuad(0f, 0f, 0f, 0.5f, 0.5f, u0 = u0, v0 = v0, u1 = u1, v1 = v1)
    }.finish()

    fun squareFrame() = MeshWriter().apply {
        val offset = 0.474f
        val edge = 0.018f
        groundQuad(0f, 0f, -offset, 0.49f, edge)
        groundQuad(0f, 0f, offset, 0.49f, edge)
        groundQuad(-offset, 0f, 0f, edge, 0.456f)
        groundQuad(offset, 0f, 0f, edge, 0.456f)
    }.finish()

    fun disc(segments: Int = 32) = MeshWriter().apply {
        require(segments >= 3)
        for (i in 0 until segments) {
            vertex(Vec3.ZERO, Vec3.UP, 0.5f, 0.5f, MeshColor())
            for (point in listOf(radial(i + 1, segments), radial(i, segments))) {
                vertex(point, Vec3.UP, point.x * 0.5f + 0.5f, point.z * 0.5f + 0.5f, MeshColor())
            }
        }
    }.finish()

    fun ring(innerRadius: Float = 0.88f, dashed: Boolean = false, segments: Int = 64) = MeshWriter().apply {
        require(innerRadius in 0f..1f && segments >= 3)
        for (i in 0 until segments) {
            if (dashed && i % 4 >= 2) continue
            val a = radial(i, segments)
            val b = radial(i + 1, segments)
            quad(b, a, a * innerRadius, b * innerRadius, Vec3.UP)
        }
    }.finish()

    fun shieldDome() = sphereMesh(hemisphere = true)
    fun sphere() = sphereMesh(hemisphere = false)

    /** Unit radius and unit length along +Y, the base sits at the origin. */
    fun cylinder(segments: Int = 8) = MeshWriter().apply {
        require(segments >= 3)
        for (i in 0 until segments) {
            val a = radial(i, segments)
            val b = radial(i + 1, segments)
            quad(a + Vec3.UP, b + Vec3.UP, b, a, (a + b).normalized())
        }
    }.finish()

    fun placeholder() = MeshWriter().apply {
        val tint = MeshColor(0.43f, 0.40f, 0.56f)
        val a = Vec3(-0.4f, 0f, -0.4f)
        val b = Vec3(0.4f, 0f, -0.4f)
        val c = Vec3(0.4f, 0f, 0.4f)
        val d = Vec3(-0.4f, 0f, 0.4f)
        val top = Vec3.UP * 0.38f
        for ((start, end) in listOf(a to b, b to c, c to d, d to a)) {
            quad(start + top, end + top, end, start, Vec3.UP.cross(end - start).normalized(), tint)
        }
        quad(a + top, b + top, c + top, d + top, Vec3.UP, tint)
        quad(d, c, b, a, Vec3.UP * -1f, tint)
    }.finish()

    private fun sphereMesh(hemisphere: Boolean): ParsedObjMesh = MeshWriter().apply {
        val segments = 24
        val rows = if (hemisphere) 6 else 12
        val startPitch = if (hemisphere) 0f else -TAU / 4f
        val span = if (hemisphere) TAU / 4f else TAU / 2f

        fun point(row: Int, column: Int): Vec3 {
            val pitch = startPitch + span * row / rows
            val horizontal = radial(column, segments) * cos(pitch)
            return Vec3(horizontal.x, sin(pitch), horizontal.z)
        }
        for (row in 0 until rows) for (column in 0 until segments) {
            val a = point(row, column)
            val b = point(row, column + 1)
            val c = point(row + 1, column + 1)
            val d = point(row + 1, column)
            for (p in listOf(a, d, c, a, c, b)) vertex(p, p.normalized(), 0f, 0f, MeshColor())
        }
    }.finish()

    private fun radial(i: Int, segments: Int): Vec3 {
        val angle = TAU * i / segments
        return Vec3(cos(angle), 0f, sin(angle))
    }

    private fun MeshWriter.groundQuad(
        x: Float, y: Float, z: Float, halfX: Float, halfZ: Float,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f
    ) = quad(
        Vec3(x - halfX, y, z - halfZ), Vec3(x + halfX, y, z - halfZ),
        Vec3(x + halfX, y, z + halfZ), Vec3(x - halfX, y, z + halfZ),
        Vec3.UP, u0 = u0, v0 = v0, u1 = u1, v1 = v1
    )
}
