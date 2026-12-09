package com.mgss.haunteddorm.game.config

import com.mgss.haunteddorm.game.model.DoorSide
import com.mgss.haunteddorm.game.model.DoorState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MetaBonuses
import com.mgss.haunteddorm.game.model.RoomShapeType
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.TileType
import com.mgss.haunteddorm.game.model.WallSegment

/**
 * 经典 16 间异形多联骨牌宿舍地图模板（36 × 35 格）。
 * 后续新增地图或修改房间形状、床位、门朝向只需编辑本文件。
 */
object DormMapTemplates {

    const val MAP_WIDTH = 36
    const val MAP_HEIGHT = 35
    val GHOST_SPAWN_POS = GridPos(18, 4)

    data class BuiltMap(
        val width: Int,
        val height: Int,
        val tiles: Array<Array<TileType>>,
        val rooms: MutableList<RoomState>,
        val ghostSpawnPos: GridPos
    )

    private data class RoomBlueprint(
        val id: Int,
        val label: String,
        val shapeType: RoomShapeType,
        val tiles: Set<GridPos>,
        val bedPos: GridPos,
        val doorInsidePos: GridPos,
        val doorSide: DoorSide,
        val isCrossfireRoom: Boolean = false
    )

    private fun rect(x0: Int, y0: Int, w: Int, h: Int): Set<GridPos> {
        val result = linkedSetOf<GridPos>()
        for (y in y0 until (y0 + h)) {
            for (x in x0 until (x0 + w)) {
                result.add(GridPos(x, y))
            }
        }
        return result
    }

    private fun outsideFrom(inside: GridPos, side: DoorSide): GridPos = when (side) {
        DoorSide.LEFT -> GridPos(inside.x - 1, inside.y)
        DoorSide.RIGHT -> GridPos(inside.x + 1, inside.y)
        DoorSide.TOP -> GridPos(inside.x, inside.y - 1)
        DoorSide.BOTTOM -> GridPos(inside.x, inside.y + 1)
    }

    private val CLASSIC_BLUEPRINTS: List<RoomBlueprint> = listOf(
        // -------- 第一排（顶部，环绕猛鬼祭坛 x=18,y=4） --------
        RoomBlueprint(
            id = 1, label = "A1", shapeType = RoomShapeType.L_SHAPE,
            tiles = rect(2, 2, 4, 3) + rect(2, 5, 2, 3), // 18格 L型
            bedPos = GridPos(2, 2), doorInsidePos = GridPos(5, 3), doorSide = DoorSide.RIGHT
        ),
        RoomBlueprint(
            id = 2, label = "B1", shapeType = RoomShapeType.CORNER_COMPACT,
            tiles = rect(8, 2, 4, 3) + setOf(GridPos(12, 2), GridPos(12, 3)), // 14格 折角紧凑房
            bedPos = GridPos(8, 2), doorInsidePos = GridPos(10, 4), doorSide = DoorSide.BOTTOM
        ),
        RoomBlueprint(
            id = 3, label = "C1", shapeType = RoomShapeType.CORNER_COMPACT,
            tiles = rect(24, 2, 4, 3) + setOf(GridPos(23, 2), GridPos(23, 3)), // 14格 折角紧凑房
            bedPos = GridPos(27, 2), doorInsidePos = GridPos(25, 4), doorSide = DoorSide.BOTTOM
        ),
        RoomBlueprint(
            id = 4, label = "D1", shapeType = RoomShapeType.NARROW_STRIP,
            tiles = rect(29, 2, 5, 3) - setOf(GridPos(33, 4), GridPos(32, 4), GridPos(31, 4)), // 12格 横向狭长条
            bedPos = GridPos(33, 2), doorInsidePos = GridPos(29, 3), doorSide = DoorSide.LEFT
        ),

        // -------- 第二排（黄金对开门交叉火力带） --------
        RoomBlueprint(
            id = 5, label = "A2", shapeType = RoomShapeType.STEPPED_LARGE,
            tiles = rect(2, 10, 4, 3) + rect(3, 13, 3, 3), // 21格 阶梯S级大房
            bedPos = GridPos(2, 10), doorInsidePos = GridPos(5, 12), doorSide = DoorSide.RIGHT
        ),
        RoomBlueprint(
            id = 6, label = "B2", shapeType = RoomShapeType.U_CONCAVE,
            // 24格 经典凹字 U 型三面火力大房：上下翼延伸包围门前凹槽
            tiles = rect(9, 9, 5, 2) + rect(9, 11, 2, 2) + rect(9, 13, 5, 2),
            bedPos = GridPos(9, 9), doorInsidePos = GridPos(10, 11), doorSide = DoorSide.RIGHT,
            isCrossfireRoom = true
        ),
        RoomBlueprint(
            id = 7, label = "C2", shapeType = RoomShapeType.L_SHAPE,
            // 21格 黄金对开门 L 型交叉火力大房（门在 x=16 与 B2 隔走廊对望）
            tiles = rect(16, 9, 3, 5) + rect(19, 9, 3, 2),
            bedPos = GridPos(21, 9), doorInsidePos = GridPos(16, 11), doorSide = DoorSide.LEFT,
            isCrossfireRoom = true
        ),
        RoomBlueprint(
            id = 8, label = "D2", shapeType = RoomShapeType.Z_SHAPE,
            tiles = rect(25, 9, 4, 3) + rect(27, 12, 4, 2), // 20格 Z型折角房
            bedPos = GridPos(30, 13), doorInsidePos = GridPos(25, 10), doorSide = DoorSide.LEFT
        ),

        // -------- 第三排（中下走廊带：T型 / 凹字 / 狭长 / 阶梯） --------
        RoomBlueprint(
            id = 9, label = "A3", shapeType = RoomShapeType.T_SHAPE,
            tiles = rect(2, 18, 6, 2) + rect(4, 20, 2, 3), // 18格 T型房
            bedPos = GridPos(2, 18), doorInsidePos = GridPos(5, 21), doorSide = DoorSide.RIGHT
        ),
        RoomBlueprint(
            id = 10, label = "B3", shapeType = RoomShapeType.U_CONCAVE,
            // 20格 凹字交叉火力房
            tiles = rect(9, 18, 4, 2) + rect(9, 20, 2, 2) + rect(9, 22, 4, 2),
            bedPos = GridPos(9, 18), doorInsidePos = GridPos(10, 20), doorSide = DoorSide.RIGHT,
            isCrossfireRoom = true
        ),
        RoomBlueprint(
            id = 11, label = "C3", shapeType = RoomShapeType.NARROW_STRIP,
            tiles = rect(16, 18, 2, 7), // 14格 经典 2x7 竖向狭长条形房
            bedPos = GridPos(16, 18), doorInsidePos = GridPos(16, 21), doorSide = DoorSide.LEFT
        ),
        RoomBlueprint(
            id = 12, label = "D3", shapeType = RoomShapeType.STEPPED_LARGE,
            tiles = rect(23, 18, 4, 3) + rect(25, 21, 5, 2), // 22格 阶梯S级大房
            bedPos = GridPos(29, 22), doorInsidePos = GridPos(23, 19), doorSide = DoorSide.LEFT
        ),

        // -------- 第四排（底部走廊带） --------
        RoomBlueprint(
            id = 13, label = "A4", shapeType = RoomShapeType.CORNER_COMPACT,
            tiles = rect(2, 29, 5, 3), // 15格 角落方正小房
            bedPos = GridPos(2, 31), doorInsidePos = GridPos(6, 30), doorSide = DoorSide.RIGHT
        ),
        RoomBlueprint(
            id = 14, label = "B4", shapeType = RoomShapeType.Z_SHAPE,
            tiles = rect(9, 28, 4, 2) + rect(11, 30, 4, 3), // 20格 Z型折角房
            bedPos = GridPos(9, 28), doorInsidePos = GridPos(11, 28), doorSide = DoorSide.TOP,
            isCrossfireRoom = true
        ),
        RoomBlueprint(
            id = 15, label = "C4", shapeType = RoomShapeType.T_SHAPE,
            tiles = rect(18, 28, 6, 2) + rect(19, 30, 4, 2), // 20格 T型凸字房
            bedPos = GridPos(23, 28), doorInsidePos = GridPos(20, 28), doorSide = DoorSide.TOP,
            isCrossfireRoom = true
        ),
        RoomBlueprint(
            id = 16, label = "D4", shapeType = RoomShapeType.L_SHAPE,
            tiles = rect(27, 28, 6, 2) + rect(29, 30, 4, 2), // 20格 L型大房
            bedPos = GridPos(32, 28), doorInsidePos = GridPos(27, 29), doorSide = DoorSide.LEFT
        )
    )

    fun createClassic16RoomMap(@Suppress("UNUSED_PARAMETER") metaBonuses: MetaBonuses = MetaBonuses()): BuiltMap {
        val tiles = Array(MAP_WIDTH) { x ->
            Array(MAP_HEIGHT) { y ->
                if (x == 0 || y == 0 || x == MAP_WIDTH - 1 || y == MAP_HEIGHT - 1) {
                    TileType.WALL
                } else {
                    TileType.CORRIDOR
                }
            }
        }

        // 标记顶部猛鬼祭坛区域（可行走）
        for (dx in -1..1) {
            for (dy in -1..1) {
                val gx = GHOST_SPAWN_POS.x + dx
                val gy = GHOST_SPAWN_POS.y + dy
                if (gx in 1 until MAP_WIDTH - 1 && gy in 1 until MAP_HEIGHT - 1) {
                    tiles[gx][gy] = TileType.GHOST_SPAWN
                }
            }
        }

        val doorLv1Hp = GameBalanceConfig.doorDef(1).maxHp
        val rooms = mutableListOf<RoomState>()

        for (bp in CLASSIC_BLUEPRINTS) {
            for (pos in bp.tiles) {
                tiles[pos.x][pos.y] = if (pos == bp.bedPos) TileType.BED else TileType.ROOM_FLOOR
            }
            val doorOut = outsideFrom(bp.doorInsidePos, bp.doorSide)
            val doorState = DoorState(
                doorTile = bp.doorInsidePos,
                doorSide = bp.doorSide,
                outsidePos = doorOut,
                insidePos = bp.doorInsidePos,
                level = 1,
                hp = doorLv1Hp,
                maxHp = doorLv1Hp,
                isClosed = false,
                isBroken = false
            )
            val wallSegments = computeWallSegments(bp.tiles, doorState)
            rooms.add(
                RoomState(
                    id = bp.id,
                    label = bp.label,
                    shapeType = bp.shapeType,
                    floorTiles = bp.tiles,
                    door = doorState,
                    bedPos = bp.bedPos,
                    bedLevel = 1,
                    isCrossfireRoom = bp.isCrossfireRoom,
                    wallSegments = wallSegments
                )
            )
        }

        return BuiltMap(
            width = MAP_WIDTH,
            height = MAP_HEIGHT,
            tiles = tiles,
            rooms = rooms,
            ghostSpawnPos = GHOST_SPAWN_POS
        )
    }

    /**
     * 校验 16 间宿舍地图数据完整性（用于 AC-1 单元测试与自定义地图防呆）。
     */
    fun validateMapIntegrity(built: BuiltMap): List<String> {
        val errors = mutableListOf<String>()
        if (built.rooms.size != 16) {
            errors.add("Expected 16 rooms, found ${built.rooms.size}")
        }
        val distinctShapes = built.rooms.map { it.shapeType }.toSet()
        if (distinctShapes.size < 5) {
            errors.add("Expected >=5 distinct RoomShapeType values, found ${distinctShapes.size}")
        }

        val seenTiles = mutableMapOf<GridPos, Int>()
        for (room in built.rooms) {
            if (room.floorTiles.isEmpty()) {
                errors.add("Room ${room.label} has empty floorTiles")
                continue
            }
            if (room.bedPos !in room.floorTiles) {
                errors.add("Room ${room.label} bedPos ${room.bedPos} not inside floorTiles")
            }
            if (room.door.insidePos !in room.floorTiles) {
                errors.add("Room ${room.label} door insidePos ${room.door.insidePos} not inside floorTiles")
            }
            if (room.door.insidePos == room.bedPos) {
                errors.add("Room ${room.label} door insidePos collides with bedPos")
            }
            val out = room.door.outsidePos
            if (out.x !in 1 until built.width - 1 || out.y !in 1 until built.height - 1) {
                errors.add("Room ${room.label} door outsidePos $out out of bounds")
            } else {
                val outTile = built.tiles[out.x][out.y]
                if (outTile != TileType.CORRIDOR && outTile != TileType.GHOST_SPAWN) {
                    errors.add("Room ${room.label} door outsidePos $out is $outTile instead of CORRIDOR")
                }
            }
            for (pos in room.floorTiles) {
                if (pos.x !in 1 until built.width - 1 || pos.y !in 1 until built.height - 1) {
                    errors.add("Room ${room.label} tile $pos out of map interior bounds")
                }
                val prev = seenTiles.put(pos, room.id)
                if (prev != null) {
                    errors.add("Tile $pos overlaps between room $prev and room ${room.id}")
                }
            }
        }
        return errors
    }

    private fun computeWallSegments(floorTiles: Set<GridPos>, door: DoorState): List<WallSegment> {
        val segs = ArrayList<WallSegment>(floorTiles.size * 2)
        for (pos in floorTiles) {
            if (GridPos(pos.x, pos.y - 1) !in floorTiles && !(pos == door.insidePos && door.doorSide == DoorSide.TOP)) {
                segs.add(WallSegment(pos.x, pos.y, pos.x + 1, pos.y))
            }
            if (GridPos(pos.x, pos.y + 1) !in floorTiles && !(pos == door.insidePos && door.doorSide == DoorSide.BOTTOM)) {
                segs.add(WallSegment(pos.x, pos.y + 1, pos.x + 1, pos.y + 1))
            }
            if (GridPos(pos.x - 1, pos.y) !in floorTiles && !(pos == door.insidePos && door.doorSide == DoorSide.LEFT)) {
                segs.add(WallSegment(pos.x, pos.y, pos.x, pos.y + 1))
            }
            if (GridPos(pos.x + 1, pos.y) !in floorTiles && !(pos == door.insidePos && door.doorSide == DoorSide.RIGHT)) {
                segs.add(WallSegment(pos.x + 1, pos.y, pos.x + 1, pos.y + 1))
            }
        }
        return segs
    }
}
