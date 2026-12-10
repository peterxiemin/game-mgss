package com.mgss.haunteddorm.ui.design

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.R

// =====================================================================
// G1 视觉基线：5 个核心界面的高保真 Compose Preview（集成 Nano Banana 美术资产）
// =====================================================================

internal data class DormPreviewSprites(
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
internal fun rememberDormPreviewSprites(): DormPreviewSprites {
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
