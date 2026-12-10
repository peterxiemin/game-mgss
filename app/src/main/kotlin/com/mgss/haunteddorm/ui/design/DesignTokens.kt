package com.mgss.haunteddorm.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 《猛鬼宿舍》全局暗夜恐怖风视觉 Token（可编辑视觉基线）。
 * 后续修改颜色、圆角与间距仅需编辑本文件。
 */
object DormTokens {
    // 核心背景与容器层级
    val NightBg = Color(0xFF0F0D18)
    val CardSurface = Color(0xFF1A1728)
    val CardElevated = Color(0xFF242038)
    val ModalBackdrop = Color(0xCC07050D)
    val BorderSubtle = Color(0xFF342E4F)
    val BorderAccent = Color(0xFF564B82)

    // 地图网格材质色
    val CorridorTileDark = Color(0xFF1E1C2E)
    val CorridorTileLight = Color(0xFF26233A)
    val RoomWoodDark = Color(0xFF3A2C24)
    val RoomWoodLight = Color(0xFF47362C)
    val WallTop = Color(0xFF534E68)
    val WallSide = Color(0xFF332F42)
    val SpawnAltarGlow = Color(0xFF7F1D3A)

    // 语义与资源强调色
    val GoldYellow = Color(0xFFFFD54F)
    val GoldDark = Color(0xFF8C6214)
    val EnergyCyan = Color(0xFF40C4FF)
    val EnergyDark = Color(0xFF0E4A6B)
    val DangerCrimson = Color(0xFFFF3B5C)
    val GhostAccent = Color(0xFFFF6B88)
    val GhostSurface = Color(0xFF471327)
    val GhostGradientTop = Color(0xFFFF5478)
    val GhostGradientBottom = Color(0xFFDF145A)
    val SafeGreen = Color(0xFF4ADE80)
    val GhostPurple = Color(0xFF9C4DFF)
    val ShieldCyan = Color(0xFF22D3EE)
    val WarningAmber = Color(0xFFFFA726)

    // 文本层级
    val TextPrimary = Color(0xFFF5F3FF)
    val TextSecondary = Color(0xFFA7A2C2)
    val TextMuted = Color(0xFF6F6A8C)

    // 角色头像色板
    val AvatarColors = listOf(
        Color(0xFF4ADE80), // 玩家绿
        Color(0xFF40C4FF), // 舍友蓝
        Color(0xFFFFD54F), // 舍友黄
        Color(0xFFFF8A65), // 舍友橙
        Color(0xFFCE93D8), // 舍友紫
        Color(0xFFF48FB1), // 舍友粉
    )

    // 尺寸与圆角 Token
    val RadiusSm = 8.dp
    val RadiusMd = 12.dp
    val RadiusLg = 16.dp
    val RadiusXl = 22.dp
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp
}
