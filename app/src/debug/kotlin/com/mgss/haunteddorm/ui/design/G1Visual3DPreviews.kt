package com.mgss.haunteddorm.ui.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.R

// =====================================================================
// G1 视觉基线：Blender 5.3.0 自制 3D 低模资产 + Compose HUD 高保真预览
// =====================================================================

@Preview(
    name = "01_大厅3D入口",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun Lobby3DVisualPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Image(
            painter = painterResource(R.drawable.bg_lobby),
            contentDescription = "午夜宿舍大厅背景",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xAA090612),
                        0.22f to Color(0x22090612),
                        0.58f to Color.Transparent,
                        0.80f to Color(0xC2090612),
                        1.0f to Color(0xF207050E)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
                .offset(y = (-28).dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Lobby3DFloatingSideBadge(R.drawable.icon_honey_badger, "蜜獾商店", "强化", DormTokens.GoldYellow, true)
            Lobby3DFloatingSideBadge(R.drawable.icon_strategy, "策略配置", "经典", DormTokens.EnergyCyan, false)
            Lobby3DFloatingSideBadge(R.drawable.sprite_ghost, "AI 观战", "倍速", DormTokens.GhostPurple, false)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xD2141022),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, DormTokens.EnergyCyan.copy(alpha = 0.85f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(color = DormTokens.EnergyCyan, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "3D",
                                color = Color(0xFF061622),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = "立体Low-Poly · 16房",
                            color = DormTokens.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Lobby3DCoinCounterPill("120")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ui_title_plaque),
                    contentDescription = "猛鬼宿舍标题牌匾",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "猛 鬼 宿 舍",
                        color = Color(0xFF1A0B08),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 3.sp,
                        modifier = Modifier.offset(x = 2.dp, y = 2.5.dp)
                    )
                    Text(
                        text = "猛 鬼 宿 舍",
                        style = TextStyle(
                            brush = Brush.verticalGradient(listOf(Color(0xFFFFF8E1), Color(0xFFFFD54F), Color(0xFFFF8F00))),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 3.sp,
                            shadow = Shadow(Color(0xCC000000), Offset(0f, 3f), 6f)
                        )
                    )
                }
            }

            Surface(
                modifier = Modifier.offset(y = (-8).dp),
                color = Color(0xE07A1228),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFFFF8FA3))
            ) {
                Text(
                    text = "3D 立体夜宿 · OpenGL ES 3.0",
                    color = Color(0xFFFFE4E8),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(modifier = Modifier.size(126.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerBottom = Offset(center.x, size.height * 0.80f)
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
                    contentDescription = "学霸小绿",
                    modifier = Modifier.size(100.dp).offset(y = (-10).dp)
                )
            }

            Surface(
                color = Color(0xD8171326),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "学霸小绿 · 经典均衡策略",
                    color = DormTokens.SafeGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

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
                    Lobby3DAvatarSlot(R.drawable.sprite_survivor, "小绿", DormTokens.SafeGreen, selected = true)
                    Lobby3DAvatarSlot(R.drawable.sprite_survivor_2, "双马尾", Color(0xFFC084FC), selected = false)
                    Lobby3DAvatarSlot(R.drawable.sprite_survivor_3, "眼镜侠", DormTokens.GoldYellow, selected = false)
                    Lobby3DAvatarSlot(R.drawable.sprite_ghost, "猛鬼", DormTokens.DangerCrimson, selected = false, isLockedHint = true)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                color = Color(0xD6151226),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.EnergyCyan.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("默认渲染视角", color = DormTokens.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Surface(color = DormTokens.EnergyCyan, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "3D 立体视角",
                            color = Color(0xFF061622),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "2D 经典",
                            color = DormTokens.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Lobby3DActionButton("开 始 躺 平", "3D 全景 · 经典 6 人局 · 16 间宿舍")

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xCC161226),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("当前：经典均衡 vs 经典猎梦", color = DormTokens.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("观战 AI 推演 >", color = Color(0xFFDAB8FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Preview(
    name = "02_3D开局倒计时选房",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun Countdown3DMapVisualPreview() {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        val w = maxWidth
        val h = maxHeight

        Image(
            painter = painterResource(R.drawable.preview_3d_bg_countdown),
            contentDescription = "Blender EEVEE 3D 倒计时选房场景",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // 玩家头顶清晰屏幕空间标记（由 3D->Screen 投影锚定）
        Surface(
            modifier = Modifier.offset(x = w * 0.355f, y = h * 0.445f),
            color = Color(0xCC0D2818),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, DormTokens.SafeGreen)
        ) {
            Text(
                text = "我",
                color = DormTokens.SafeGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            PreviewHudBar(
                coins = "20", coinRate = "+0",
                energy = "0", energyRate = "+0",
                alive = "6/6", timer = "24s",
                isCountdown = true, ghostStatus = "待入场",
                speed = "1x"
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.CardSurface.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.72f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "3D低机位跟随 · 请尽快进入空宿舍上床关门",
                        color = DormTokens.SafeGreen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MiniMap3DPreviewBox(ghostActive = false, pitchDeg = 40f)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 10.dp)
                    .size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    drawCircle(color = Color(0x88161326), radius = r, center = center)
                    drawCircle(color = DormTokens.BorderAccent, radius = r, center = center, style = Stroke(width = 3f))
                    drawCircle(
                        color = DormTokens.SafeGreen.copy(alpha = 0.88f),
                        radius = r * 0.34f,
                        center = Offset(center.x + r * 0.25f, center.y - r * 0.14f)
                    )
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                color = Color(0xBA141022),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.BorderAccent.copy(alpha = 0.7f))
            ) {
                Text(
                    text = "拖地平移 · 双指捏合缩放/旋转",
                    color = DormTokens.TextSecondary,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                horizontalAlignment = Alignment.End
            ) {
                Camera3DControlBar(is3D = true, pitchLabel = "低镜", zoomLabel = "105%")
                PreviewDockTile(R.drawable.icon_action_sleep, "上床", Color(0xEC11301D), DormTokens.SafeGreen, DormTokens.SafeGreen)
            }
        }
    }
}

@Preview(
    name = "03_3D室内点选与建造面板",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun BuildSheet3DVisualPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        Image(
            painter = painterResource(R.drawable.preview_3d_bg_build),
            contentDescription = "Blender EEVEE 3D 室内建造场景",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            PreviewHudBar(
                coins = "640", coinRate = "+16",
                energy = "84", energyRate = "+4",
                alive = "6/6", timer = "01:42",
                isCountdown = false, ghostStatus = "Lv.2 ♥ 680/680",
                speed = "1x"
            )
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 26.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("空地建造 · 宿舍 B2 (4, 10)", color = DormTokens.TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Text("关闭", color = DormTokens.TextSecondary, fontSize = 13.sp)
                }

                Spacer(modifier = Modifier.height(10.dp))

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
                        Text("基础设施 (4)", color = DormTokens.GoldYellow, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("黑科技道具 (15)", color = DormTokens.EnergyCyan, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Build3DCardItem("炮台", "自动锁定并炮击猛鬼", "8 金币", DormTokens.GoldYellow, R.drawable.sprite_turret, Modifier.weight(1f))
                        Build3DCardItem("游戏机", "持续产出电力解锁科技", "200 金币", DormTokens.GoldYellow, R.drawable.sprite_console, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Build3DCardItem("维修台", "持续百分比维修房门", "64 金币", DormTokens.GoldYellow, R.drawable.sprite_repair, Modifier.weight(1f))
                        Build3DCardItem("矿机", "额外产出高额金币", "128 金币", DormTokens.GoldYellow, R.drawable.sprite_mine, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Build3DCardItem("能量罩", "门残血触发3s无敌护盾", "64 电力", DormTokens.EnergyCyan, R.drawable.sprite_shield_tech, Modifier.weight(1f))
                        Build3DCardItem("电磁线圈", "释放连锁电弧高额伤", "96 电力", DormTokens.EnergyCyan, R.drawable.sprite_tech_tesla_coil, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Preview(
    name = "04_3D猛鬼狂暴攻门战斗态",
    showSystemUi = true,
    device = "spec:width=411dp,height=891dp,dpi=420"
)
@Composable
fun GhostBattle3DVisualPreview() {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        val w = maxWidth
        val h = maxHeight

        Image(
            painter = painterResource(R.drawable.preview_3d_bg_combat),
            contentDescription = "Blender EEVEE 3D 战斗态场景",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color(0x48FF1744))
                    )
                )
        )

        // 屏幕空间猛鬼血条与伤害跳字（由 3D->Screen 投影锚定）
        Column(
            modifier = Modifier.offset(x = w * 0.295f, y = h * 0.378f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Lv.4 狂暴中",
                style = TextStyle(
                    color = DormTokens.GoldYellow,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(Color.Black, Offset(1f, 1f), 3f)
                )
            )
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(9.dp)
                    .background(Color(0xDD000000), RoundedCornerShape(3.dp))
                    .padding(1.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Box(modifier = Modifier.fillMaxWidth(0.45f).height(4.dp).background(DormTokens.DangerCrimson))
                    Box(modifier = Modifier.fillMaxWidth(0.65f).height(2.dp).background(DormTokens.GhostPurple))
                }
            }
        }
        Text(
            text = "-420",
            modifier = Modifier.offset(x = w * 0.44f, y = h * 0.445f),
            style = TextStyle(
                color = Color(0xFFFF5252),
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                shadow = Shadow(Color.Black, Offset(1f, 1f), 4f)
            )
        )

        // 房门护盾血条标签
        Column(
            modifier = Modifier.offset(x = w * 0.165f, y = h * 0.415f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "门L6",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(Color.Black, Offset(1f, 1f), 3f)
                )
            )
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(5.dp)
                    .background(Color(0xDD000000), RoundedCornerShape(2.dp))
                    .padding(1.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(0.75f).fillMaxSize().background(DormTokens.ShieldCyan))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            PreviewHudBar(
                coins = "1,280", coinRate = "+32",
                energy = "146", energyRate = "+8",
                alive = "5/6", timer = "02:58",
                isCountdown = false, ghostStatus = "Lv.4 ♥ 1420/3600",
                speed = "2x"
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = DormTokens.DangerCrimson.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF8FA3)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "警报：Lv.4 猛鬼开启【狂暴】正在强攻你的宿舍门！",
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                MiniMap3DPreviewBox(ghostActive = true, pitchDeg = 50f)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
                horizontalAlignment = Alignment.End
            ) {
                Camera3DControlBar(is3D = true, pitchLabel = "俯视", zoomLabel = "115%")
                PreviewDockTile(R.drawable.icon_action_repair, "就绪", Color(0xEC11301D), DormTokens.SafeGreen, DormTokens.SafeGreen)
                PreviewDockTile(R.drawable.icon_action_home, "B2", DormTokens.CardElevated.copy(alpha = 0.92f), DormTokens.BorderAccent)
                PreviewDockTile(R.drawable.icon_action_ghost, "L4", Color(0xEE451328), DormTokens.DangerCrimson)
            }
        }
    }
}

// =====================================================================
// 共享 Compose HUD 子组件
// =====================================================================

@Composable
private fun Lobby3DCoinCounterPill(amount: String) {
    Surface(
        color = Color(0xD81B1424),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.8f))
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painter = painterResource(R.drawable.icon_honey_badger), contentDescription = "蜜獾币", modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "蜜獾币 ", color = DormTokens.TextSecondary, fontSize = 11.sp)
            Text(text = amount, color = DormTokens.GoldYellow, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun Lobby3DFloatingSideBadge(
    @DrawableRes iconRes: Int,
    label: String,
    subTag: String,
    rimColor: Color,
    showRedDot: Boolean
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                modifier = Modifier.size(54.dp),
                shape = CircleShape,
                color = Color(0xDA151122),
                border = BorderStroke(2.dp, rimColor),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Image(painter = painterResource(iconRes), contentDescription = label, modifier = Modifier.size(38.dp))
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
                Surface(color = rimColor, shape = RoundedCornerShape(6.dp)) {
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
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black, Offset(0f, 2f), 4f)
            )
        )
    }
}

@Composable
private fun Lobby3DAvatarSlot(
    @DrawableRes drawableRes: Int,
    label: String,
    ringColor: Color,
    selected: Boolean,
    isLockedHint: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(50.dp)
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
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = if (selected) ringColor else DormTokens.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun Lobby3DActionButton(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF7B0C24))
            .border(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFF5C7A), Color(0xFFE61E4D), Color(0xFFB81139)))),
            contentAlignment = Alignment.Center
        ) {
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
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 4.sp,
                        shadow = Shadow(Color(0xAA3B0210), Offset(0f, 3f), 4f)
                    )
                )
                Text(text = subtitle, color = Color(0xFFFFD8DF), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PreviewHudBar(
    coins: String,
    coinRate: String,
    energy: String,
    energyRate: String,
    alive: String,
    timer: String,
    isCountdown: Boolean,
    ghostStatus: String,
    speed: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.icon_hud_coin), contentDescription = "金币", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(coins, color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" $coinRate", color = DormTokens.GoldYellow.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.icon_hud_energy), contentDescription = "电力", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(energy, color = DormTokens.EnergyCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" $energyRate", color = DormTokens.EnergyCyan.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Text(text = "👤 $alive", color = DormTokens.SafeGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                    Text(
                        text = "⏱ $timer",
                        color = if (isCountdown) DormTokens.WarningAmber else DormTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.icon_action_ghost), contentDescription = "猛鬼", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = ghostStatus, color = DormTokens.DangerCrimson, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = DormTokens.GhostPurple.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
                    ) {
                        Text(speed, color = Color(0xFFE5D1FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                    Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                        Text("🔊", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                    Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                        Text("?", color = DormTokens.EnergyCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                    Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                        Text("⏸", color = DormTokens.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Camera3DControlBar(is3D: Boolean, pitchLabel: String, zoomLabel: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
        Surface(
            color = DormTokens.CardElevated.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.2.dp, DormTokens.EnergyCyan.copy(alpha = 0.72f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = if (is3D) DormTokens.EnergyCyan else DormTokens.NightBg,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (is3D) "3D" else "2D",
                        color = if (is3D) Color(0xFF061622) else DormTokens.TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Text("⟲", color = DormTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                Surface(color = DormTokens.NightBg, shape = RoundedCornerShape(8.dp)) {
                    Text(pitchLabel, color = DormTokens.GoldYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
                Text("⟳", color = DormTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }

        Surface(
            color = DormTokens.CardElevated.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("－", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
                Text(zoomLabel, fontSize = 10.sp, color = DormTokens.TextSecondary, fontWeight = FontWeight.Bold)
                Text("＋", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun PreviewDockTile(
    @DrawableRes iconRes: Int,
    badge: String,
    bgColor: Color,
    borderColor: Color,
    badgeColor: Color = DormTokens.TextPrimary
) {
    Surface(
        modifier = Modifier.size(width = 58.dp, height = 58.dp),
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.3.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Image(painter = painterResource(iconRes), contentDescription = badge, modifier = Modifier.size(30.dp))
            Text(
                text = badge,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = badgeColor,
                fontWeight = FontWeight.Bold,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
            )
        }
    }
}

@Composable
private fun MiniMap3DPreviewBox(ghostActive: Boolean, pitchDeg: Float) {
    Surface(
        color = Color(0xDC0F0C1A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent),
        modifier = Modifier.size(width = 88.dp, height = 86.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val cell = size.width / 16f
            fun drawPoly(rects: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>, color: Color) {
                rects.forEach { (pos, sz) ->
                    drawRect(color, Offset(pos.first * cell, pos.second * cell), Size(sz.first * cell, sz.second * cell))
                }
            }
            drawPoly(listOf((0.3f to 0.5f) to (3.5f to 2.4f), (0.3f to 2.9f) to (1.8f to 1.4f)), DormTokens.EnergyCyan.copy(alpha = 0.55f))
            drawPoly(listOf((12.2f to 0.5f) to (3.5f to 2.0f), (13.9f to 2.5f) to (1.8f to 1.8f)), Color(0xFF5A1D2B))
            drawCircle(DormTokens.DangerCrimson.copy(alpha = 0.85f), radius = 3.2f, center = Offset(8f * cell, 1.5f * cell))
            drawPoly(listOf((2.2f to 4.5f) to (3.8f to 1.2f), (2.2f to 5.7f) to (2.1f to 1.4f), (2.2f to 7.1f) to (3.8f to 1.2f)), DormTokens.SafeGreen)
            drawPoly(listOf((7.2f to 4.5f) to (2.2f to 3.8f), (9.4f to 4.5f) to (2.8f to 1.8f)), DormTokens.EnergyCyan.copy(alpha = 0.72f))
            drawPoly(listOf((1.0f to 9.5f) to (4.5f to 1.4f), (2.3f to 10.9f) to (2.0f to 1.8f)), DormTokens.EnergyCyan.copy(alpha = 0.6f))
            drawPoly(listOf((9.8f to 9.5f) to (5.6f to 1.6f), (11.5f to 11.1f) to (3.9f to 1.6f)), DormTokens.EnergyCyan.copy(alpha = 0.55f))

            if (ghostActive) {
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 5.5f, center = Offset(6.2f * cell, 6.4f * cell))
                drawCircle(DormTokens.DangerCrimson, radius = 4.0f, center = Offset(6.2f * cell, 6.4f * cell))
            } else {
                drawCircle(Color.White, radius = 5.0f, center = Offset(5.8f * cell, 6.0f * cell))
                drawCircle(DormTokens.SafeGreen, radius = 3.5f, center = Offset(5.8f * cell, 6.0f * cell))
            }

            val topHalf = if (pitchDeg < 45f) 3.4f else 4.2f
            val botHalf = if (pitchDeg < 45f) 5.2f else 5.6f
            val frustum = Path().apply {
                moveTo((6.2f - topHalf) * cell, 2.2f * cell)
                lineTo((6.2f + topHalf) * cell, 2.2f * cell)
                lineTo((6.2f + botHalf) * cell, 10.8f * cell)
                lineTo((6.2f - botHalf) * cell, 10.8f * cell)
                close()
            }
            drawPath(frustum, Color.White.copy(alpha = 0.92f), style = Stroke(width = 2f))
        }
    }
}

@Composable
private fun Build3DCardItem(
    name: String,
    desc: String,
    cost: String,
    costColor: Color,
    @DrawableRes drawableRes: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderAccent)
    ) {
        Row(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DormTokens.NightBg),
                contentAlignment = Alignment.Center
            ) {
                Image(painter = painterResource(drawableRes), contentDescription = name, modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.width(7.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(name, color = DormTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(desc, color = DormTokens.TextSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(cost, color = costColor, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
