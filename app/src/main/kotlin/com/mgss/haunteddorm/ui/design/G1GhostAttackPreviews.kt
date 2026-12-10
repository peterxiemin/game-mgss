package com.mgss.haunteddorm.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.R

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
internal fun GhostHunterPreviewHudBar() {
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
internal fun GhostPreviewActionTile(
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

