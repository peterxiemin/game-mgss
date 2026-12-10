package com.mgss.haunteddorm.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mgss.haunteddorm.game.model.GridPos

/**
 * 2D 大地图相机控制器：支持单指拖拽自由平移、双指捏合缩放、点击小地图瞬移视角与自动跟随切换。
 */
class CameraController(
    val mapWidth: Int,
    val mapHeight: Int,
    val baseTilePx: Float = 104f
) {
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set
    var zoom by mutableFloatStateOf(1.0f)
        private set
    var isFollowingPlayer by mutableStateOf(true)
    var isFollowingGhost by mutableStateOf(false)

    private var viewportW = 1080f
    private var viewportH = 1920f
    private var initialized = false

    val tilePx: Float get() = baseTilePx * zoom

    fun updateViewport(width: Float, height: Float, initialFocusX: Float, initialFocusY: Float) {
        if (width <= 0f || height <= 0f) return
        viewportW = width
        viewportH = height
        if (!initialized) {
            initialized = true
            centerOnWorld(initialFocusX, initialFocusY)
        } else {
            clampOffsets()
        }
    }

    fun panBy(dxScreen: Float, dyScreen: Float) {
        isFollowingPlayer = false
        isFollowingGhost = false
        offsetX += dxScreen
        offsetY += dyScreen
        clampOffsets()
    }

    fun zoomBy(factor: Float, pivotX: Float, pivotY: Float) {
        val oldZoom = zoom
        val newZoom = (oldZoom * factor).coerceIn(0.45f, 2.60f)
        if (newZoom == oldZoom) return
        val worldX = (pivotX - offsetX) / (baseTilePx * oldZoom)
        val worldY = (pivotY - offsetY) / (baseTilePx * oldZoom)
        zoom = newZoom
        offsetX = pivotX - worldX * (baseTilePx * newZoom)
        offsetY = pivotY - worldY * (baseTilePx * newZoom)
        clampOffsets()
    }

    fun zoomCentered(factor: Float) {
        zoomBy(factor, viewportW / 2f, viewportH / 2f)
    }

    fun centerOnWorld(worldX: Float, worldY: Float) {
        offsetX = viewportW / 2f - worldX * tilePx
        offsetY = viewportH / 2f - worldY * tilePx
        clampOffsets()
    }

    fun smoothFollowWorld(worldX: Float, worldY: Float, dt: Float, responsiveness: Float = 9.5f) {
        val alpha = (1f - kotlin.math.exp(-responsiveness * dt)).coerceIn(0f, 1f)
        val targetX = viewportW / 2f - worldX * tilePx
        val targetY = viewportH / 2f - worldY * tilePx
        offsetX += (targetX - offsetX) * alpha
        offsetY += (targetY - offsetY) * alpha
        clampOffsets()
    }

    fun jumpFromMiniMap(normX: Float, normY: Float) {
        isFollowingPlayer = false
        isFollowingGhost = false
        centerOnWorld(
            normX.coerceIn(0f, 1f) * mapWidth,
            normY.coerceIn(0f, 1f) * mapHeight
        )
    }

    fun screenToTile(screenX: Float, screenY: Float): GridPos? {
        val gx = ((screenX - offsetX) / tilePx).toInt()
        val gy = ((screenY - offsetY) / tilePx).toInt()
        if (gx !in 0 until mapWidth || gy !in 0 until mapHeight) return null
        return GridPos(gx, gy)
    }

    fun centerWorldX(): Float = ((viewportW * 0.5f - offsetX) / tilePx).coerceIn(0f, mapWidth.toFloat())

    fun centerWorldY(): Float = ((viewportH * 0.5f - offsetY) / tilePx).coerceIn(0f, mapHeight.toFloat())

    /**
     * 返回当前屏幕视口覆盖的世界网格区域 (left, top, width, height)，供小地图渲染白色视野框。
     */
    fun visibleTileBounds(): FloatArray {
        val left = (-offsetX / tilePx).coerceIn(0f, mapWidth.toFloat())
        val top = (-offsetY / tilePx).coerceIn(0f, mapHeight.toFloat())
        val right = ((viewportW - offsetX) / tilePx).coerceIn(0f, mapWidth.toFloat())
        val bottom = ((viewportH - offsetY) / tilePx).coerceIn(0f, mapHeight.toFloat())
        return floatArrayOf(left, top, (right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f))
    }

    private fun clampOffsets() {
        val worldW = mapWidth * tilePx
        val worldH = mapHeight * tilePx
        val marginX = viewportW * 0.25f
        val marginY = viewportH * 0.25f
        val minX = viewportW - worldW - marginX
        val maxX = marginX
        val minY = viewportH - worldH - marginY
        val maxY = marginY
        offsetX = offsetX.coerceIn(minOf(minX, maxX), maxOf(minX, maxX))
        offsetY = offsetY.coerceIn(minOf(minY, maxY), maxOf(minY, maxY))
    }
}
