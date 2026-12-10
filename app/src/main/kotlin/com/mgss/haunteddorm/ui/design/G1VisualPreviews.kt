package com.mgss.haunteddorm.ui.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.R
import kotlin.math.atan2
import kotlin.math.roundToInt

// =====================================================================
// G1 视觉基线：5 个核心界面的高保真 Compose Preview（集成 Nano Banana 美术资产）
// =====================================================================

private data class DormPreviewSprites(
    val ghost: ImageBitmap,
    val ghostAttack: ImageBitmap,
    val survivor: ImageBitmap,
    val bed: ImageBitmap,
    val doorWood: ImageBitmap,
    val doorIron: ImageBitmap,
    val turret: ImageBitmap,
    val console: ImageBitmap,
    val repair: ImageBitmap,
    val mine: ImageBitmap,
    val shieldTech: ImageBitmap,
    val talismanTech: ImageBitmap
)

@Composable
private fun rememberDormPreviewSprites(): DormPreviewSprites {
    return DormPreviewSprites(
        ghost = ImageBitmap.imageResource(R.drawable.sprite_ghost),
        ghostAttack = ImageBitmap.imageResource(R.drawable.sprite_ghost_attack),
        survivor = ImageBitmap.imageResource(R.drawable.sprite_survivor),
        bed = ImageBitmap.imageResource(R.drawable.sprite_bed),
        doorWood = ImageBitmap.imageResource(R.drawable.sprite_door_wood),
        doorIron = ImageBitmap.imageResource(R.drawable.sprite_door_iron),
        turret = ImageBitmap.imageResource(R.drawable.sprite_turret),
        console = ImageBitmap.imageResource(R.drawable.sprite_console),
        repair = ImageBitmap.imageResource(R.drawable.sprite_repair),
        mine = ImageBitmap.imageResource(R.drawable.sprite_mine),
        shieldTech = ImageBitmap.imageResource(R.drawable.sprite_shield_tech),
        talismanTech = ImageBitmap.imageResource(R.drawable.sprite_talisman_tech)
    )
}

@Preview(
    name = "01_大厅主界面",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun LobbyVisualPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        // 1. 全屏午夜血月宿舍主视觉插画（保留中景通透感）
        Image(
            painter = painterResource(R.drawable.bg_lobby),
            contentDescription = "午夜宿舍大厅背景",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 仅顶部与底部做轻度暗角渐变，让中景血月、牌坊与鬼影充分透出
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xAA090612),
                        0.22f to Color(0x22090612),
                        0.58f to Color.Transparent,
                        0.82f to Color(0xB8090612),
                        1.0f to Color(0xEC07050E)
                    )
                )
        )

        // 2. 右侧经典手游悬浮图标栏（蜜獾商店 / 策略配置 / AI观战）
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
                .offset(y = (-24).dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LobbyFloatingSideBadge(
                iconRes = R.drawable.icon_honey_badger,
                label = "蜜獾商店",
                subTag = "强化",
                rimColor = DormTokens.GoldYellow,
                showRedDot = true
            )
            LobbyFloatingSideBadge(
                iconRes = R.drawable.icon_strategy,
                label = "策略配置",
                subTag = "经典",
                rimColor = DormTokens.EnergyCyan,
                showRedDot = false
            )
            LobbyFloatingSideBadge(
                iconRes = R.drawable.sprite_ghost,
                label = "AI 观战",
                subTag = "倍速",
                rimColor = DormTokens.GhostPurple,
                showRedDot = false
            )
        }

        // 3. 主竖向游戏大厅排版（顶部资源条 -> 牌匾标题 -> 中心角色底座 -> 3D立体主按钮）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部资源与版本条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xC8141022),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
                ) {
                    Text(
                        text = "经典 16 房 · V1.0",
                        color = DormTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                LobbyCoinCounterPill(amount = "120")
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 铁皮木质标题牌匾 + 多重描边立体文字
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ui_title_plaque),
                    contentDescription = "猛鬼宿舍标题牌匾",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        // 深色厚描边底影
                        Text(
                            text = "猛 鬼 宿 舍",
                            color = Color(0xFF1A0B08),
                            fontSize = 31.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 3.sp,
                            modifier = Modifier.offset(x = 2.dp, y = 2.5.dp)
                        )
                        Text(
                            text = "猛 鬼 宿 舍",
                            style = TextStyle(
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color(0xFFFFF8E1),
                                        Color(0xFFFFD54F),
                                        Color(0xFFFF8F00)
                                    )
                                ),
                                fontSize = 31.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 3.sp,
                                shadow = Shadow(
                                    color = Color(0xCC000000),
                                    offset = Offset(0f, 3f),
                                    blurRadius = 6f
                                )
                            )
                        )
                    }
                }
            }

            // 牌匾下方飘带副标题
            Surface(
                modifier = Modifier.offset(y = (-8).dp),
                color = Color(0xE07A1228),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFFFF8FA3))
            ) {
                Text(
                    text = "躺平发育 · 策略可定制版",
                    color = Color(0xFFFFE4E8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // 中下部：聚光灯英雄展示台 + 4位造型迥异的角色头像条
            Box(
                modifier = Modifier.size(134.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerBottom = Offset(center.x, size.height * 0.80f)
                    // 聚光灯底座椭圆光环
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(Color(0x884ADE80), Color(0x2240C4FF), Color.Transparent),
                            center = centerBottom,
                            radius = size.width * 0.48f
                        ),
                        topLeft = Offset(size.width * 0.08f, size.height * 0.64f),
                        size = Size(size.width * 0.84f, size.height * 0.30f)
                    )
                    drawOval(
                        color = DormTokens.SafeGreen.copy(alpha = 0.85f),
                        topLeft = Offset(size.width * 0.16f, size.height * 0.69f),
                        size = Size(size.width * 0.68f, size.height * 0.20f),
                        style = Stroke(width = 3f)
                    )
                }
                Image(
                    painter = painterResource(R.drawable.sprite_survivor),
                    contentDescription = "当前角色学霸小绿",
                    modifier = Modifier
                        .size(108.dp)
                        .offset(y = (-10).dp)
                )
            }

            // 角色铭牌
            Surface(
                color = Color(0xD8171326),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "学霸小绿 · 经典均衡策略",
                    color = DormTokens.SafeGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4 个完全独立美术造型角色选择栏（无单色剪影）
            Surface(
                color = Color(0xCC141022),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, DormTokens.BorderAccent)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LobbyAvatarSlot(
                        drawableRes = R.drawable.sprite_survivor,
                        label = "小绿",
                        ringColor = DormTokens.SafeGreen,
                        selected = true
                    )
                    LobbyAvatarSlot(
                        drawableRes = R.drawable.sprite_survivor_2,
                        label = "双马尾",
                        ringColor = Color(0xFFC084FC),
                        selected = false
                    )
                    LobbyAvatarSlot(
                        drawableRes = R.drawable.sprite_survivor_3,
                        label = "眼镜侠",
                        ringColor = DormTokens.GoldYellow,
                        selected = false
                    )
                    LobbyAvatarSlot(
                        drawableRes = R.drawable.sprite_ghost,
                        label = "猛鬼(二期)",
                        ringColor = DormTokens.DangerCrimson,
                        selected = false,
                        isLockedHint = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3D 立体厚边游戏主行动按钮：「开 始 躺 平」
            Lobby3DPlayButton(
                title = "开 始 躺 平",
                subtitle = "经典 6 人局 · 16 间宿舍"
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 底部简洁策略 & 观战快捷条
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xCC161226),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "当前：经典均衡 vs 经典猎梦",
                        color = DormTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "观战 AI 推演 >",
                        color = Color(0xFFDAB8FF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Preview(
    name = "02_开局倒计时选房",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun CountdownMapVisualPreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSampleDormMap(
                sprites = sprites,
                isCombat = false,
                focusPlayerRoom = false
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 12.dp, end = 12.dp)
        ) {
            TopGameHudBar(
                coins = "20",
                coinRate = "+0/s",
                energy = "0",
                energyRate = "+0/s",
                alive = "6/6",
                ghostLv = "待刷新",
                timerLabel = "倒计时 24s",
                timerAccent = DormTokens.WarningAmber,
                speed = "1x"
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.CardSurface.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "请尽快进入空宿舍上床关门！点击地板或用摇杆移动",
                        color = DormTokens.SafeGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                MiniMapPreviewBox(ghostActive = false)
            }
        }

        // 底部中央：地图平移缩放提示胶囊
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
            color = Color(0xBA141022),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent.copy(alpha = 0.7f))
        ) {
            Text(
                text = "单指拖拽平移大地图 · 双指捏合缩放",
                color = DormTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // 左下虚拟摇杆
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 22.dp, bottom = 36.dp)
                .size(116.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(color = Color(0x661A1728), radius = r, center = center)
                drawCircle(
                    color = DormTokens.BorderAccent,
                    radius = r,
                    center = center,
                    style = Stroke(width = 3f)
                )
                drawCircle(
                    color = DormTokens.SafeGreen.copy(alpha = 0.85f),
                    radius = r * 0.36f,
                    center = Offset(center.x + r * 0.25f, center.y - r * 0.15f)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 46.dp),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                color = DormTokens.SafeGreen,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = "上床睡觉",
                    color = Color(0xFF072512),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Preview(
    name = "03_宿舍建造与黑科技面板",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun BuildSheetVisualPreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(470.dp)
        ) {
            drawSampleDormMap(
                sprites = sprites,
                isCombat = false,
                focusPlayerRoom = true
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 12.dp, end = 12.dp)
        ) {
            TopGameHudBar(
                coins = "640",
                coinRate = "+16/s",
                energy = "84",
                energyRate = "+4/s",
                alive = "6/6",
                ghostLv = "Lv.2",
                timerLabel = "01:42",
                timerAccent = DormTokens.TextPrimary,
                speed = "1x"
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "空地建造 · 宿舍 B2 (14, 18)",
                        color = DormTokens.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "关闭",
                        color = DormTokens.TextSecondary,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DormTokens.NightBg)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(DormTokens.CardElevated)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "基础设施 (4)",
                            color = DormTokens.GoldYellow,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "黑科技道具 (9)",
                            color = DormTokens.EnergyCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BuildCardPreviewItem(
                            name = "扫帚炮台",
                            desc = "自动攻击射程内猛鬼",
                            cost = "8 金币",
                            costColor = DormTokens.GoldYellow,
                            drawableRes = R.drawable.sprite_turret,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                        BuildCardPreviewItem(
                            name = "游戏机",
                            desc = "每秒稳定产出 +1 电力",
                            cost = "200 金币",
                            costColor = DormTokens.GoldYellow,
                            drawableRes = R.drawable.sprite_console,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BuildCardPreviewItem(
                            name = "维修台",
                            desc = "自动恢复房门 2%/秒",
                            cost = "64 金币",
                            costColor = DormTokens.GoldYellow,
                            drawableRes = R.drawable.sprite_repair,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                        BuildCardPreviewItem(
                            name = "铜矿机",
                            desc = "额外产出 +8 金币/秒",
                            cost = "128 金币",
                            costColor = DormTokens.GoldYellow,
                            drawableRes = R.drawable.sprite_mine,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BuildCardPreviewItem(
                            name = "能量罩",
                            desc = "门残血触发 3s 无敌盾",
                            cost = "64 电力",
                            costColor = DormTokens.EnergyCyan,
                            drawableRes = R.drawable.sprite_shield_tech,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                        BuildCardPreviewItem(
                            name = "符咒弹射器",
                            desc = "打断猛鬼狂暴并眩晕",
                            cost = "64 电力",
                            costColor = DormTokens.EnergyCyan,
                            drawableRes = R.drawable.sprite_talisman_tech,
                            affordable = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Preview(
    name = "04_猛鬼狂暴攻门战斗态",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun GhostBattleVisualPreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSampleDormMap(
                sprites = sprites,
                isCombat = true,
                focusPlayerRoom = false
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0x55FF1744)),
                    center = center,
                    radius = size.maxDimension * 0.62f
                ),
                size = size
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 12.dp, end = 12.dp)
        ) {
            TopGameHudBar(
                coins = "1,280",
                coinRate = "+32/s",
                energy = "146",
                energyRate = "+8/s",
                alive = "5/6",
                ghostLv = "Lv.4",
                timerLabel = "02:58",
                timerAccent = DormTokens.TextPrimary,
                speed = "2x"
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.DangerCrimson.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "警报：Lv.4 猛鬼开启【狂暴】正在强攻你的宿舍门！",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MiniMapPreviewBox(ghostActive = true)
            }
        }

        // 底部中央：地图平移缩放提示胶囊
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
            color = Color(0xBA141022),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent.copy(alpha = 0.7f))
        ) {
            Text(
                text = "单指拖拽全图观察 · 点击小地图瞬移视角",
                color = DormTokens.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End
        ) {
            QuickActionChip(
                title = "应急维修",
                subtitle = "就绪 · 35%HP",
                bgColor = DormTokens.SafeGreen,
                fgColor = Color(0xFF062511)
            )
            QuickActionChip(
                title = "回到房间",
                subtitle = "B2 宿舍",
                bgColor = DormTokens.CardElevated,
                fgColor = DormTokens.TextPrimary
            )
            QuickActionChip(
                title = "追踪猛鬼",
                subtitle = "Lv.4 狂暴中",
                bgColor = DormTokens.CardElevated,
                fgColor = DormTokens.DangerCrimson
            )
        }
    }
}

@Preview(
    name = "05_对局结算弹窗",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun ResultModalVisualPreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSampleDormMap(sprites = sprites, isCombat = true, focusPlayerRoom = false)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DormTokens.ModalBackdrop),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                color = DormTokens.CardSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = DormTokens.SafeGreen.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = "天亮幸存 / 成功猎杀",
                            color = DormTokens.SafeGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "大 获 全 胜",
                        color = DormTokens.GoldYellow,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 3.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "交叉火力成功击杀 Lv.7 猛鬼",
                        color = DormTokens.TextSecondary,
                        fontSize = 13.sp
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("存活时长", "04:32", DormTokens.TextPrimary, Modifier.weight(1f))
                            StatTile("猛鬼最高", "Lv.7", DormTokens.DangerCrimson, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("总输出伤害", "48,200", DormTokens.EnergyCyan, Modifier.weight(1f))
                            StatTile("舍友存活", "5 / 6", DormTokens.SafeGreen, Modifier.weight(1f))
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Surface(
                        color = DormTokens.GoldYellow.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "获得蜜獾币奖励",
                                color = DormTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "+35 蜜獾币",
                                color = DormTokens.GoldYellow,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {},
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DormTokens.BorderAccent)
                        ) {
                            Text("返回大厅", color = DormTokens.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {},
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DormTokens.SafeGreen,
                                contentColor = Color(0xFF062511)
                            )
                        ) {
                            Text("再来一局", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Preview(
    name = "G1_01_猛鬼普通攻门挥爪动作",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun GhostDoorAttackNormalPreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSampleDormMap(
                sprites = sprites,
                isCombat = true,
                focusPlayerRoom = false,
                ghostAttackMode = GhostAttackPreviewMode.NORMAL
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 12.dp, end = 12.dp)
        ) {
            TopGameHudBar(
                coins = "860",
                coinRate = "+24/s",
                energy = "112",
                energyRate = "+6/s",
                alive = "6/6",
                ghostLv = "Lv.2",
                timerLabel = "03:45",
                timerAccent = DormTokens.TextPrimary,
                speed = "1x"
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.DangerCrimson.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "警报：Lv.2 猛鬼正在挥爪强攻你的宿舍门！",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MiniMapPreviewBox(ghostActive = true)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.End
        ) {
            QuickActionChip(
                title = "应急维修",
                subtitle = "就绪 · 62%HP",
                bgColor = DormTokens.SafeGreen,
                fgColor = Color(0xFF062511)
            )
            QuickActionChip(
                title = "回到房间",
                subtitle = "B2 宿舍",
                bgColor = DormTokens.CardElevated,
                fgColor = DormTokens.TextPrimary
            )
            QuickActionChip(
                title = "追踪猛鬼",
                subtitle = "Lv.2 攻门中",
                bgColor = DormTokens.CardElevated,
                fgColor = DormTokens.DangerCrimson
            )
        }
    }
}

@Preview(
    name = "G1_02_猎梦者狂暴攻门挥爪与爪痕",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun GhostDoorAttackRagePreview() {
    val sprites = rememberDormPreviewSprites()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSampleDormMap(
                sprites = sprites,
                isCombat = true,
                focusPlayerRoom = false,
                ghostAttackMode = GhostAttackPreviewMode.RAGE
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0x4DFF1744)),
                    center = center,
                    radius = size.maxDimension * 0.64f
                ),
                size = size
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 42.dp, start = 12.dp, end = 12.dp)
        ) {
            GhostHunterPreviewHudBar()
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.GhostSurface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.7f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "狂暴挥爪强攻 B2 铁门 · 攻速 +35% / 伤害 +35%",
                        color = DormTokens.GhostAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MiniMapPreviewBox(ghostActive = true)
            }
        }

        // 左下角：猎梦者虚拟摇杆预览
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(Color(0x88140E1E))
                    .border(1.5.dp, DormTokens.DangerCrimson.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = (-14).dp, y = (-4).dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFFFF7A96), DormTokens.DangerCrimson)
                            )
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = "推杆顶门自动挥爪",
                color = DormTokens.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // 右下角：缩放胶囊 + 猎梦者 2x2 技能面板
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = Color(0xCC141022),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, DormTokens.BorderAccent.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "－   100%   ＋",
                    color = DormTokens.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostPreviewActionTile("狂暴", "释放中", DormTokens.DangerCrimson, highlighted = true)
                    GhostPreviewActionTile("震撼", "Lv.5解锁", DormTokens.GhostPurple, highlighted = false)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostPreviewActionTile("回祭坛", "撤退回血", DormTokens.SafeGreen, highlighted = false)
                    GhostPreviewActionTile("锁定鬼", "跟随中", DormTokens.GoldYellow, highlighted = true)
                }
            }
        }
    }
}

@Composable
private fun GhostHunterPreviewHudBar() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.95f),
        shape = RoundedCornerShape(DormTokens.RadiusLg),
        border = BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = DormTokens.GhostSurface,
                    shape = RoundedCornerShape(DormTokens.RadiusSm),
                    border = BorderStroke(1.dp, DormTokens.DangerCrimson)
                ) {
                    Text(
                        text = "Lv.4 猎梦",
                        color = DormTokens.GhostAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DormTokens.NightBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .height(7.dp)
                                .background(Brush.horizontalGradient(listOf(DormTokens.DangerCrimson, DormTokens.GhostAccent)))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DormTokens.NightBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.68f)
                                .height(7.dp)
                                .background(Brush.horizontalGradient(listOf(DormTokens.GhostPurple, DormTokens.EnergyCyan)))
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("♥ 1820/2800", color = Color(0xFFFFCED9), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    Text("XP 68%", color = Color(0xFFC6A1FF), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("猎物 5/6", color = DormTokens.GhostAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(DormTokens.RadiusSm)) {
                    Text(
                        text = "天亮 03:42",
                        color = DormTokens.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    color = DormTokens.GhostPurple.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "1x",
                        color = Color(0xFFE0CCFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GhostPreviewActionTile(
    label: String,
    status: String,
    accent: Color,
    highlighted: Boolean
) {
    Surface(
        modifier = Modifier.size(width = 78.dp, height = 56.dp),
        color = if (highlighted) accent.copy(alpha = 0.24f) else DormTokens.CardSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, accent.copy(alpha = if (highlighted) 0.95f else 0.45f))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(label, color = DormTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(status, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// =====================================================================
// 共享视觉子组件与 Canvas 精灵绘制辅助
// =====================================================================

@Composable
private fun LobbyCoinCounterPill(amount: String) {
    Surface(
        color = Color(0xD81B1424),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.8f))
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.icon_honey_badger),
                contentDescription = "蜜獾币",
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "蜜獾币 ", color = DormTokens.TextSecondary, fontSize = 11.sp)
            Text(
                text = amount,
                color = DormTokens.GoldYellow,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun LobbyFloatingSideBadge(
    @DrawableRes iconRes: Int,
    label: String,
    subTag: String,
    rimColor: Color,
    showRedDot: Boolean
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = Color(0xDA151122),
                border = BorderStroke(2.dp, rimColor),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = label,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            if (showRedDot) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(DormTokens.DangerCrimson)
                        .border(1.5.dp, Color.White, CircleShape)
                )
            } else {
                Surface(
                    color = rimColor,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = subTag,
                        color = Color(0xFF0A0812),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = TextStyle(
                color = DormTokens.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 4f)
            )
        )
    }
}

@Composable
private fun LobbyAvatarSlot(
    @DrawableRes drawableRes: Int,
    label: String,
    ringColor: Color,
    selected: Boolean,
    isLockedHint: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) ringColor.copy(alpha = 0.24f) else Color(0xFF201A32))
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) ringColor else ringColor.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(drawableRes),
                contentDescription = label,
                alpha = if (isLockedHint) 0.72f else 1f,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) ringColor else DormTokens.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun Lobby3DPlayButton(
    title: String,
    subtitle: String
) {
    // 外层深红底唇（制造 3D 按钮厚度）
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF7B0C24))
            .border(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
    ) {
        // 上层亮面渐变主体（留出底部 6dp 立体边）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFF5C7A),
                            Color(0xFFE61E4D),
                            Color(0xFFB81139)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            // 顶部高光条
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Color.White.copy(alpha = 0.16f))
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 4.sp,
                        shadow = Shadow(color = Color(0xAA3B0210), offset = Offset(0f, 3f), blurRadius = 4f)
                    )
                )
                Text(
                    text = subtitle,
                    color = Color(0xFFFFD8DF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun TopGameHudBar(
    coins: String,
    coinRate: String,
    energy: String,
    energyRate: String,
    alive: String,
    ghostLv: String,
    timerLabel: String,
    timerAccent: Color,
    speed: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("金币 $coins", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(coinRate, color = DormTokens.TextSecondary, fontSize = 10.sp)
            }
            Column {
                Text("电力 $energy", color = DormTokens.EnergyCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(energyRate, color = DormTokens.TextSecondary, fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("存活 $alive", color = DormTokens.SafeGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("鬼 $ghostLv", color = DormTokens.DangerCrimson, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Surface(
                color = DormTokens.CardElevated,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = timerLabel,
                    color = timerAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
            Surface(
                color = DormTokens.GhostPurple.copy(alpha = 0.25f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.6f))
            ) {
                Text(
                    text = speed,
                    color = Color(0xFFE0CCFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniMapPreviewBox(ghostActive: Boolean) {
    Surface(
        color = Color(0xD8100C1A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent),
        modifier = Modifier.size(width = 86.dp, height = 104.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val cell = size.width / 16f
            // 16 间真实异形房间轮廓（L型 / 凹字U型 / T型 / 狭长条形 / 阶梯大房）
            fun drawMiniPoly(rects: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>, color: Color) {
                rects.forEach { (pos, sz) ->
                    drawRect(
                        color = color,
                        topLeft = Offset(pos.first * cell, pos.second * cell),
                        size = Size(sz.first * cell, sz.second * cell)
                    )
                }
            }
            // Row 1 (顶部：两侧边房 + 中央猛鬼祭坛)
            drawMiniPoly(listOf((0.3f to 0.5f) to (3.5f to 2.4f), (0.3f to 2.9f) to (1.8f to 1.4f)), DormTokens.EnergyCyan.copy(alpha = 0.55f)) // L形
            drawMiniPoly(listOf((12.2f to 0.5f) to (3.5f to 2.0f), (13.9f to 2.5f) to (1.8f to 1.8f)), Color(0xFF5A1D2B)) // 淘汰房
            drawCircle(DormTokens.DangerCrimson.copy(alpha = 0.8f), radius = 3.2f, center = Offset(8f * cell, 1.5f * cell))

            // Row 2 (中上：玩家凹字U形房 + 右侧L形交叉火力房 + 边缘房)
            // 玩家凹字房
            drawMiniPoly(listOf((2.2f to 5.2f) to (3.8f to 1.3f), (2.2f to 6.5f) to (2.1f to 1.6f), (2.2f to 8.1f) to (3.8f to 1.3f)), DormTokens.SafeGreen)
            // 右侧 L 形交叉火力房
            drawMiniPoly(listOf((7.2f to 5.2f) to (2.2f to 4.2f), (9.4f to 5.2f) to (2.8f to 2.0f)), DormTokens.EnergyCyan.copy(alpha = 0.72f))
            // 右侧边缘折角房
            drawMiniPoly(listOf((13.2f to 5.2f) to (2.5f to 3.8f)), DormTokens.TextMuted.copy(alpha = 0.5f))

            // Row 3 (中下：T形房 + 狭长条形房 + 阶梯房)
            drawMiniPoly(listOf((1.0f to 10.6f) to (4.5f to 1.5f), (2.3f to 12.1f) to (2.0f to 2.0f)), DormTokens.EnergyCyan.copy(alpha = 0.6f)) // T形
            drawMiniPoly(listOf((6.8f to 10.6f) to (1.6f to 4.0f)), DormTokens.TextMuted.copy(alpha = 0.5f)) // 狭长房
            drawMiniPoly(listOf((9.8f to 10.6f) to (5.6f to 1.8f), (11.5f to 12.4f) to (3.9f to 1.8f)), DormTokens.EnergyCyan.copy(alpha = 0.55f)) // 阶梯大房

            // Row 4 (底部：Z形房 + 宽大凹房 + 角落房)
            drawMiniPoly(listOf((0.6f to 15.8f) to (3.2f to 1.5f), (2.0f to 17.3f) to (3.2f to 1.6f)), DormTokens.TextMuted.copy(alpha = 0.45f)) // Z形
            drawMiniPoly(listOf((6.8f to 15.8f) to (4.4f to 2.8f)), DormTokens.EnergyCyan.copy(alpha = 0.55f))
            drawMiniPoly(listOf((12.4f to 15.8f) to (3.2f to 2.8f)), DormTokens.TextMuted.copy(alpha = 0.45f))

            if (ghostActive) {
                drawCircle(
                    color = DormTokens.DangerCrimson,
                    radius = 4.5f,
                    center = Offset(6.2f * cell, 7.2f * cell)
                )
            }

            // 白色当前相机视野框（表明大地图可拖拽平移查看不同区域）
            drawRect(
                color = Color.White.copy(alpha = 0.9f),
                topLeft = Offset(1.2f * cell, 3.6f * cell),
                size = Size(10.8f * cell, 11.4f * cell),
                style = Stroke(width = 2.2f)
            )
        }
    }
}

@Composable
private fun BuildCardPreviewItem(
    name: String,
    desc: String,
    cost: String,
    costColor: Color,
    @DrawableRes drawableRes: Int,
    affordable: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (affordable) DormTokens.BorderAccent else DormTokens.BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DormTokens.NightBg),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = name,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = DormTokens.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = desc,
                    color = DormTokens.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = cost,
                    color = costColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    title: String,
    subtitle: String,
    bgColor: Color,
    fgColor: Color
) {
    Surface(
        color = bgColor.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DormTokens.BorderAccent)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = title, color = fgColor, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            Text(text = subtitle, color = fgColor.copy(alpha = 0.85f), fontSize = 10.sp)
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, color = DormTokens.TextSecondary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(3.dp))
            Text(text = value, color = valueColor, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

private fun DrawScope.drawSpriteCentered(
    bitmap: ImageBitmap,
    center: Offset,
    drawSize: Float,
    angleDeg: Float = 0f,
    flipX: Boolean = false,
    scaleX: Float = 1f,
    scaleY: Float = 1f
) {
    val half = drawSize / 2f
    val dstOffset = IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt())
    val dstSize = IntSize(drawSize.roundToInt().coerceAtLeast(1), drawSize.roundToInt().coerceAtLeast(1))
    if (angleDeg != 0f || flipX || scaleX != 1f || scaleY != 1f) {
        val effScaleX = if (flipX) -scaleX else scaleX
        withTransform({
            if (angleDeg != 0f) rotate(degrees = angleDeg, pivot = center)
            if (effScaleX != 1f || scaleY != 1f) scale(scaleX = effScaleX, scaleY = scaleY, pivot = center)
        }) {
            drawImage(image = bitmap, dstOffset = dstOffset, dstSize = dstSize)
        }
    } else {
        drawImage(image = bitmap, dstOffset = dstOffset, dstSize = dstSize)
    }
}

private enum class GhostAttackPreviewMode { NONE, NORMAL, RAGE }

private fun DrawScope.drawPreviewClawSlash(
    center: Offset,
    tile: Float,
    rage: Boolean
) {
    val span = tile * if (rage) 0.88f else 0.68f
    val mainColor = if (rage) Color(0xFFFF1744) else Color(0xFFDC2626)
    val coreColor = if (rage) Color(0xFFFFD6DF) else Color(0xFFFF8A9B)
    val offsets = listOf(-0.24f, 0f, 0.24f)
    offsets.forEachIndexed { idx, frac ->
        val shift = frac * span
        val p1 = Offset(center.x - span * 0.42f + shift * 0.35f, center.y - span * 0.46f + shift)
        val p2 = Offset(center.x + span * 0.44f + shift * 0.35f, center.y + span * 0.46f + shift)
        val width = (if (idx == 1) 7.5f else 5.2f) * if (rage) 1.2f else 1.0f
        drawLine(mainColor.copy(alpha = 0.92f), p1, p2, strokeWidth = width, cap = StrokeCap.Round)
        drawLine(coreColor.copy(alpha = 0.90f), p1, p2, strokeWidth = width * 0.42f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawPreviewDamageLabel(text: String, cx: Float, cy: Float, textSizePx: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF3B5C.toInt()
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = textSizePx
        isFakeBoldText = true
        setShadowLayer(4f, 0f, 2f, 0xCC000000.toInt())
    }
    drawContext.canvas.nativeCanvas.drawText(text, cx, cy, paint)
}

private enum class DoorSide { LEFT, RIGHT, TOP, BOTTOM }

private data class PreviewRoomSpec(
    val tiles: Set<Pair<Int, Int>>,
    val bedTile: Pair<Int, Int>,
    val doorTile: Pair<Int, Int>,
    val doorSide: DoorSide,
    val isPlayer: Boolean,
    val turrets: List<Pair<Int, Int>> = emptyList(),
    val consoles: List<Pair<Int, Int>> = emptyList(),
    val extras: List<Pair<Pair<Int, Int>, ImageBitmap>> = emptyList()
)

private fun rectTiles(x0: Int, y0: Int, w: Int, h: Int): Set<Pair<Int, Int>> {
    val set = linkedSetOf<Pair<Int, Int>>()
    for (y in y0 until (y0 + h)) {
        for (x in x0 until (x0 + w)) {
            set.add(x to y)
        }
    }
    return set
}

private fun DrawScope.drawSampleDormMap(
    sprites: DormPreviewSprites,
    isCombat: Boolean,
    focusPlayerRoom: Boolean,
    ghostAttackMode: GhostAttackPreviewMode = GhostAttackPreviewMode.NONE
) {
    val isAttackFocus = ghostAttackMode != GhostAttackPreviewMode.NONE
    val tile = when {
        isAttackFocus -> 84f
        focusPlayerRoom -> 72f
        else -> 54f
    }
    val originX = when {
        isAttackFocus -> -tile * 0.45f
        focusPlayerRoom -> -tile * 1.1f
        else -> -tile * 0.4f
    }
    val originY = when {
        isAttackFocus -> -tile * 2.0f
        focusPlayerRoom -> -tile * 4.1f
        else -> 0f
    }
    val cols = (size.width / tile).toInt() + 4
    val rows = (size.height / tile).toInt() + 4

    // 走廊格棋盘底色
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            drawRect(
                color = if ((r + c) % 2 == 0) DormTokens.CorridorTileDark else DormTokens.CorridorTileLight,
                topLeft = Offset(c * tile, r * tile),
                size = Size(tile, tile)
            )
        }
    }

    // 顶部猛鬼祭坛（位于两排宿舍上方中央走廊）
    if (!focusPlayerRoom) {
        val altarCenter = Offset(originX + 8.0f * tile, originY + 4.3f * tile)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(DormTokens.DangerCrimson.copy(alpha = 0.45f), Color.Transparent),
                center = altarCenter,
                radius = tile * 1.6f
            ),
            radius = tile * 1.6f,
            center = altarCenter
        )
        drawCircle(
            color = DormTokens.DangerCrimson,
            radius = tile * 0.72f,
            center = altarCenter,
            style = Stroke(width = 3f)
        )
    }

    // 1. 玩家凹字型（U-Shape）纵深交叉火力大房 B2：左右两翼环抱门前走廊凹槽
    val playerRoomTiles = rectTiles(2, 6, 5, 2) + rectTiles(2, 8, 3, 2) + rectTiles(2, 10, 5, 2)
    val ghostWorldPos = Offset(originX + 6.05f * tile, originY + 9.0f * tile)

    val rooms = buildList {
        add(
            PreviewRoomSpec(
                tiles = playerRoomTiles,
                bedTile = 2 to 6,
                doorTile = 4 to 8,
                doorSide = DoorSide.RIGHT,
                isPlayer = true,
                turrets = listOf(5 to 7, 4 to 9, 5 to 10),
                consoles = listOf(3 to 8, 3 to 9),
                extras = listOf(
                    (3 to 7) to sprites.repair,
                    (3 to 10) to sprites.shieldTech,
                    (4 to 10) to sprites.talismanTech
                )
            )
        )
        if (!focusPlayerRoom) {
            // 2. 对面 L 型交叉火力大房 C2（跨越走廊与 B2 协同打击）
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(8, 6, 3, 6) + rectTiles(11, 6, 4, 3),
                    bedTile = 13 to 6,
                    doorTile = 8 to 8,
                    doorSide = DoorSide.LEFT,
                    isPlayer = false,
                    turrets = if (isCombat) listOf(8 to 7, 8 to 9, 9 to 8) else emptyList(),
                    consoles = if (isCombat) listOf(10 to 7) else emptyList()
                )
            )
            // 3. 下左 T 型 / 凸字房 B3
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(1, 14, 6, 2) + rectTiles(2, 16, 4, 3) + rectTiles(3, 19, 2, 1),
                    bedTile = 1 to 14,
                    doorTile = 5 to 17,
                    doorSide = DoorSide.RIGHT,
                    isPlayer = false,
                    turrets = if (isCombat) listOf(5 to 16) else emptyList()
                )
            )
            // 4. 下中 狭长条形房 2x6 C3
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(9, 14, 2, 6),
                    bedTile = 9 to 14,
                    doorTile = 9 to 17,
                    doorSide = DoorSide.LEFT,
                    isPlayer = false
                )
            )
            // 5. 右侧边缘溢出屏幕的大阶梯房 D3（直观体现大地图向屏幕外延展可拖拽）
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(13, 13, 4, 3) + rectTiles(15, 16, 4, 3),
                    bedTile = 15 to 14,
                    doorTile = 13 to 14,
                    doorSide = DoorSide.LEFT,
                    isPlayer = false
                )
            )
            // 6. 左侧屏幕边缘外延倒 L 房 A2
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(-2, 7, 2, 5) + rectTiles(0, 10, 1, 2),
                    bedTile = -1 to 8,
                    doorTile = 0 to 10,
                    doorSide = DoorSide.RIGHT,
                    isPlayer = false
                )
            )
            // 7. 底部 Z 形折角房 B4 与 宽大凹房 C4（延伸出屏幕底部）
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(1, 22, 4, 2) + rectTiles(3, 24, 4, 3),
                    bedTile = 1 to 22,
                    doorTile = 4 to 23,
                    doorSide = DoorSide.TOP,
                    isPlayer = false
                )
            )
            add(
                PreviewRoomSpec(
                    tiles = rectTiles(9, 22, 6, 4) + rectTiles(11, 26, 4, 2),
                    bedTile = 13 to 22,
                    doorTile = 10 to 22,
                    doorSide = DoorSide.TOP,
                    isPlayer = false
                )
            )
        }
    }

    rooms.forEach { room ->
        drawIrregularDormRoom(
            room = room,
            sprites = sprites,
            originX = originX,
            originY = originY,
            tile = tile,
            isCombat = isCombat,
            aimTarget = ghostWorldPos
        )
    }

    // 选定空地高亮框（BuildSheet 态，位于凹字房下翼空地）
    if (focusPlayerRoom) {
        drawRoundRect(
            color = DormTokens.GoldYellow,
            topLeft = Offset(originX + 5 * tile + 3f, originY + 10 * tile + 3f),
            size = Size(tile - 6f, tile - 6f),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = 4f)
        )
    }

    // 倒计时阶段：走廊中的 Nano Banana 舍友角色
    if (!isCombat && !focusPlayerRoom) {
        drawSpriteCentered(
            bitmap = sprites.survivor,
            center = Offset(originX + 6.5f * tile, originY + 8.6f * tile),
            drawSize = tile * 0.95f
        )
        drawSpriteCentered(
            bitmap = sprites.survivor,
            center = Offset(originX + 7.5f * tile, originY + 12.2f * tile),
            drawSize = tile * 0.92f
        )
    }

    // 猛鬼狂暴攻门 + 凹字房三面火力 & 对门跨房交叉火力弹道
    if (isCombat) {
        val isRagePreview = ghostAttackMode != GhostAttackPreviewMode.NORMAL
        val isAttackPreview = ghostAttackMode != GhostAttackPreviewMode.NONE
        val doorImpactCenter = Offset(originX + 4.95f * tile, originY + 8.50f * tile)
        val ghostDrawPos = when (ghostAttackMode) {
            GhostAttackPreviewMode.NONE -> ghostWorldPos
            GhostAttackPreviewMode.NORMAL -> Offset(originX + 5.92f * tile, originY + 8.58f * tile)
            GhostAttackPreviewMode.RAGE -> Offset(originX + 5.80f * tile, originY + 8.55f * tile)
        }
        val auraColor = if (isRagePreview) Color(0x99FF1744) else Color(0x55FF3B5C)
        val auraRadius = tile * if (isRagePreview) 1.55f else 1.25f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(auraColor, Color.Transparent),
                center = ghostDrawPos,
                radius = auraRadius
            ),
            radius = auraRadius,
            center = ghostDrawPos
        )
        drawSpriteCentered(
            bitmap = if (isAttackPreview) sprites.ghostAttack else sprites.ghost,
            center = ghostDrawPos,
            drawSize = tile * if (ghostAttackMode == GhostAttackPreviewMode.RAGE) 1.42f else 1.30f,
            angleDeg = when (ghostAttackMode) {
                GhostAttackPreviewMode.NONE -> 0f
                GhostAttackPreviewMode.NORMAL -> -14f
                GhostAttackPreviewMode.RAGE -> -20f
            },
            flipX = isAttackPreview,
            scaleX = if (isAttackPreview) 1.10f else 1f,
            scaleY = if (isAttackPreview) 0.93f else 1f
        )
        if (isAttackPreview) {
            drawCircle(
                color = Color.White.copy(alpha = 0.24f),
                radius = tile * 0.56f,
                center = doorImpactCenter
            )
            drawPreviewClawSlash(
                center = doorImpactCenter,
                tile = tile,
                rage = ghostAttackMode == GhostAttackPreviewMode.RAGE
            )
            drawPreviewDamageLabel(
                text = if (ghostAttackMode == GhostAttackPreviewMode.RAGE) "-54" else "-28",
                cx = doorImpactCenter.x - tile * 0.08f,
                cy = doorImpactCenter.y - tile * 0.72f,
                textSizePx = tile * 0.34f
            )
        }
        drawRect(
            color = Color(0xCC000000),
            topLeft = Offset(ghostDrawPos.x - tile * 0.72f, ghostDrawPos.y - tile * 0.92f),
            size = Size(tile * 1.44f, 10f)
        )
        drawRect(
            color = DormTokens.DangerCrimson,
            topLeft = Offset(ghostDrawPos.x - tile * 0.72f, ghostDrawPos.y - tile * 0.92f),
            size = Size(tile * 0.96f, 10f)
        )

        // 交叉火力：玩家凹字房上/中/下翼炮台 + 对面 L 型房炮台同时集火！
        val shots = listOf(
            Offset(originX + 5.5f * tile, originY + 7.5f * tile),
            Offset(originX + 4.5f * tile, originY + 9.5f * tile),
            Offset(originX + 5.5f * tile, originY + 10.5f * tile),
            Offset(originX + 8.5f * tile, originY + 7.5f * tile),
            Offset(originX + 8.5f * tile, originY + 9.5f * tile)
        )
        shots.forEach { origin ->
            val mid = Offset((origin.x + ghostDrawPos.x) * 0.56f, (origin.y + ghostDrawPos.y) * 0.56f)
            drawLine(
                color = DormTokens.GoldYellow.copy(alpha = 0.65f),
                start = origin,
                end = mid,
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            drawCircle(color = DormTokens.EnergyCyan, radius = 5.5f, center = mid)
        }
    }
}

private fun DrawScope.drawIrregularDormRoom(
    room: PreviewRoomSpec,
    sprites: DormPreviewSprites,
    originX: Float,
    originY: Float,
    tile: Float,
    isCombat: Boolean,
    aimTarget: Offset
) {
    // 1. 仅在多边形格网内绘制宿舍木地板
    room.tiles.forEach { (gx, gy) ->
        val left = originX + gx * tile
        val top = originY + gy * tile
        drawRect(
            color = if ((gx + gy) % 2 == 0) DormTokens.RoomWoodDark else DormTokens.RoomWoodLight,
            topLeft = Offset(left, top),
            size = Size(tile, tile)
        )
        if (room.isPlayer) {
            drawRect(
                color = DormTokens.SafeGreen.copy(alpha = 0.08f),
                topLeft = Offset(left, top),
                size = Size(tile, tile)
            )
        }
    }

    // 2. 自动沿多边形外轮廓绘制立体混凝土墙壁（跳过房门所在边）
    room.tiles.forEach { (gx, gy) ->
        val left = originX + gx * tile
        val top = originY + gy * tile
        val right = left + tile
        val bottom = top + tile

        if ((gx to (gy - 1)) !in room.tiles && !(gx == room.doorTile.first && gy == room.doorTile.second && room.doorSide == DoorSide.TOP)) {
            drawLine(DormTokens.WallSide, Offset(left - 3f, top), Offset(right + 3f, top), strokeWidth = 10f)
            drawLine(DormTokens.WallTop, Offset(left - 2f, top), Offset(right + 2f, top), strokeWidth = 5f)
        }
        if ((gx to (gy + 1)) !in room.tiles && !(gx == room.doorTile.first && gy == room.doorTile.second && room.doorSide == DoorSide.BOTTOM)) {
            drawLine(DormTokens.WallSide, Offset(left - 3f, bottom), Offset(right + 3f, bottom), strokeWidth = 10f)
            drawLine(DormTokens.WallTop, Offset(left - 2f, bottom), Offset(right + 2f, bottom), strokeWidth = 5f)
        }
        if (((gx - 1) to gy) !in room.tiles && !(gx == room.doorTile.first && gy == room.doorTile.second && room.doorSide == DoorSide.LEFT)) {
            drawLine(DormTokens.WallSide, Offset(left, top - 3f), Offset(left, bottom + 3f), strokeWidth = 10f)
            drawLine(DormTokens.WallTop, Offset(left, top - 2f), Offset(left, bottom + 2f), strokeWidth = 5f)
        }
        if (((gx + 1) to gy) !in room.tiles && !(gx == room.doorTile.first && gy == room.doorTile.second && room.doorSide == DoorSide.RIGHT)) {
            drawLine(DormTokens.WallSide, Offset(right, top - 3f), Offset(right, bottom + 3f), strokeWidth = 10f)
            drawLine(DormTokens.WallTop, Offset(right, top - 2f), Offset(right, bottom + 2f), strokeWidth = 5f)
        }
    }

    // 3. 床位精灵
    val bedCenter = Offset(originX + (room.bedTile.first + 0.5f) * tile, originY + (room.bedTile.second + 0.65f) * tile)
    drawSpriteCentered(sprites.bed, bedCenter, tile * 1.12f)
    if (room.isPlayer) {
        drawSpriteCentered(sprites.survivor, Offset(bedCenter.x, bedCenter.y - tile * 0.12f), tile * 0.72f)
    }

    // 4. 房门精灵（支持上下左右朝向）
    val doorCx = when (room.doorSide) {
        DoorSide.LEFT -> originX + room.doorTile.first * tile
        DoorSide.RIGHT -> originX + (room.doorTile.first + 1) * tile
        else -> originX + (room.doorTile.first + 0.5f) * tile
    }
    val doorCy = when (room.doorSide) {
        DoorSide.TOP -> originY + room.doorTile.second * tile
        DoorSide.BOTTOM -> originY + (room.doorTile.second + 1) * tile
        else -> originY + (room.doorTile.second + 0.5f) * tile
    }
    val doorRot = if (room.doorSide == DoorSide.TOP || room.doorSide == DoorSide.BOTTOM) 90f else 0f
    drawSpriteCentered(
        bitmap = if (isCombat && room.isPlayer) sprites.doorIron else sprites.doorWood,
        center = Offset(doorCx, doorCy),
        drawSize = tile * 1.1f,
        angleDeg = doorRot
    )
    if (isCombat && room.isPlayer) {
        drawArc(
            color = DormTokens.ShieldCyan.copy(alpha = 0.78f),
            startAngle = -90f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(doorCx - tile * 0.48f, doorCy - tile * 0.68f),
            size = Size(tile * 0.96f, tile * 1.36f),
            style = Stroke(width = 4f)
        )
    }

    // 5. 室内炮台、游戏机、维修台与黑科技
    room.turrets.forEach { (tx, ty) ->
        val center = Offset(originX + (tx + 0.5f) * tile, originY + (ty + 0.5f) * tile)
        val angle = Math.toDegrees(atan2((aimTarget.y - center.y).toDouble(), (aimTarget.x - center.x).toDouble())).toFloat()
        drawSpriteCentered(sprites.turret, center, tile * 0.9f, angleDeg = if (isCombat) angle else 0f)
    }
    room.consoles.forEach { (cx, cy) ->
        val center = Offset(originX + (cx + 0.5f) * tile, originY + (cy + 0.5f) * tile)
        drawSpriteCentered(sprites.console, center, tile * 0.88f)
    }
    room.extras.forEach { (pos, bmp) ->
        val center = Offset(originX + (pos.first + 0.5f) * tile, originY + (pos.second + 0.5f) * tile)
        drawSpriteCentered(bmp, center, tile * 0.86f)
    }
}
