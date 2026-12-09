package com.mgss.haunteddorm.game.engine

import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.model.TileType
import java.util.ArrayDeque

/**
 * 宿舍网格 BFS 最短路径寻路器。
 * 严格约束跨房间必须经过对应房门（outsidePos <-> insidePos），严禁穿墙。
 */
object GridPathfinder {

    private val DIRS = arrayOf(
        1 to 0,
        -1 to 0,
        0 to 1,
        0 to -1
    )

    fun findRoomAt(state: GameState, pos: GridPos): RoomState? {
        if (pos.x !in 0 until state.mapWidth || pos.y !in 0 until state.mapHeight) return null
        val rid = state.roomGrid[pos.y * state.mapWidth + pos.x]
        return if (rid >= 0) state.roomByIdMap[rid] else null
    }

    fun isWalkableTile(
        state: GameState,
        pos: GridPos,
        allowedRoomIds: Set<Int>
    ): Boolean {
        if (pos.x !in 0 until state.mapWidth || pos.y !in 0 until state.mapHeight) return false
        val tile = state.tiles[pos.x][pos.y]
        return when (tile) {
            TileType.CORRIDOR, TileType.GHOST_SPAWN -> true
            TileType.ROOM_FLOOR, TileType.BED, TileType.DOOR -> {
                val room = findRoomAt(state, pos)
                room != null && (room.id in allowedRoomIds || room.door.isBroken)
            }
            TileType.WALL, TileType.VOID -> false
        }
    }

    fun canStep(
        state: GameState,
        from: GridPos,
        to: GridPos,
        allowedRoomIds: Set<Int>
    ): Boolean {
        if (!isWalkableTile(state, to, allowedRoomIds)) return false
        val fromRoom = findRoomAt(state, from)
        val toRoom = findRoomAt(state, to)

        // 同属走廊或同一间房内部直接通行
        if (fromRoom == null && toRoom == null) return true
        if (fromRoom != null && toRoom != null) {
            return fromRoom.id == toRoom.id
        }

        // 走廊 <-> 房间边界：仅当恰好经过该房间的房门内外格时允许通过
        val room = fromRoom ?: toRoom!!
        val isAllowedDoor = room.id in allowedRoomIds || room.door.isBroken
        if (!isAllowedDoor) return false
        return (from == room.door.outsidePos && to == room.door.insidePos) ||
            (from == room.door.insidePos && to == room.door.outsidePos)
    }

    /**
     * 圆形碰撞体可行走判定：检查 (x, y) ± radius 包围盒覆盖的所有网格及内部相邻跨格边均合法通行，
     * 彻底杜绝靠墙蹭入、斜角穿墙或挤过已关宿舍门。
     */
    fun isPositionWalkable(
        state: GameState,
        x: Float,
        y: Float,
        radius: Float,
        allowedRoomIds: Set<Int>
    ): Boolean {
        val minGx = kotlin.math.floor((x - radius).toDouble()).toInt()
        val maxGx = kotlin.math.floor((x + radius).toDouble()).toInt()
        val minGy = kotlin.math.floor((y - radius).toDouble()).toInt()
        val maxGy = kotlin.math.floor((y + radius).toDouble()).toInt()

        for (gx in minGx..maxGx) {
            for (gy in minGy..maxGy) {
                if (!isWalkableTile(state, GridPos(gx, gy), allowedRoomIds)) return false
            }
        }
        for (gx in minGx until maxGx) {
            for (gy in minGy..maxGy) {
                if (!canStep(state, GridPos(gx, gy), GridPos(gx + 1, gy), allowedRoomIds)) return false
            }
        }
        for (gx in minGx..maxGx) {
            for (gy in minGy until maxGy) {
                if (!canStep(state, GridPos(gx, gy), GridPos(gx, gy + 1), allowedRoomIds)) return false
            }
        }
        return true
    }

    fun findPath(
        state: GameState,
        start: GridPos,
        goal: GridPos,
        allowedRoomIds: Set<Int> = emptySet()
    ): List<GridPos> {
        if (start == goal) return emptyList()
        if (!isWalkableTile(state, goal, allowedRoomIds)) return emptyList()

        val w = state.mapWidth
        val h = state.mapHeight
        val total = w * h
        val visited = BooleanArray(total)
        val parent = IntArray(total) { -1 }

        val startIdx = start.y * w + start.x
        val goalIdx = goal.y * w + goal.x
        if (startIdx !in 0 until total || goalIdx !in 0 until total) return emptyList()

        val queue = ArrayDeque<Int>()
        visited[startIdx] = true
        queue.add(startIdx)

        var found = false
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (cur == goalIdx) {
                found = true
                break
            }
            val cx = cur % w
            val cy = cur / w
            val curPos = GridPos(cx, cy)

            for ((dx, dy) in DIRS) {
                val nx = cx + dx
                val ny = cy + dy
                if (nx !in 0 until w || ny !in 0 until h) continue
                val nIdx = ny * w + nx
                if (visited[nIdx]) continue
                val nextPos = GridPos(nx, ny)
                if (canStep(state, curPos, nextPos, allowedRoomIds)) {
                    visited[nIdx] = true
                    parent[nIdx] = cur
                    queue.add(nIdx)
                }
            }
        }

        if (!found) return emptyList()
        val path = ArrayList<GridPos>()
        var trace = goalIdx
        while (trace != startIdx && trace != -1) {
            path.add(GridPos(trace % w, trace / w))
            trace = parent[trace]
        }
        path.reverse()
        return path
    }
}
