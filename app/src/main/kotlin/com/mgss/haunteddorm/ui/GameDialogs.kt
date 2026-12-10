package com.mgss.haunteddorm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.UpgradeStatus
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.ui.design.DormTokens

internal fun previewRangeTilesFor(type: BuildingType, level: Int, room: RoomState?): Float {
    val watchMult = if (room?.hasTech(BuildingType.WATCH_TOWER) == true) 1.30f else 1.0f
    return when (type) {
        BuildingType.TURRET -> GameBalanceConfig.turretDef(level).rangeTiles * watchMult
        BuildingType.FROST_TURRET -> 7.0f * watchMult
        BuildingType.TESLA_COIL -> 6.5f * watchMult
        BuildingType.GUILLOTINE -> 6.5f
        else -> 0f
    }
}

@Composable
internal fun BuildFacilitySheet(
    room: RoomState,
    coins: Int,
    energy: Int,
    energyCostMult: Float,
    onInspectedTypeChange: (BuildingType) -> Unit,
    onBuild: (BuildingType) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val items = if (selectedTab == 0) BuildingType.BUILDABLE_BASIC else BuildingType.BUILDABLE_TECH
    var inspectedType by remember(selectedTab) { mutableStateOf(items.first()) }
    LaunchedEffect(inspectedType) {
        onInspectedTypeChange(inspectedType)
    }

    val (selCoin, selEnergy) = GameBalanceConfig.buildCost(inspectedType, 1, energyCostMult)
    val selAtLimit = room.countType(inspectedType) >= inspectedType.maxPerRoom
    val selAffordable = !selAtLimit && coins >= selCoin && energy >= selEnergy
    val selCostStr = if (selAtLimit) "已达房间上限" else buildingCostLabel(inspectedType, 1, energyCostMult)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x44000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures {} },
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${room.label} 建造 · ",
                            color = DormTokens.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Image(painter = painterResource(R.drawable.icon_hud_coin), contentDescription = "金币", modifier = Modifier.size(15.dp))
                        Text(" $coins  ", color = DormTokens.GoldYellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Image(painter = painterResource(R.drawable.icon_hud_energy), contentDescription = "电力", modifier = Modifier.size(15.dp))
                        Text(" $energy", color = DormTokens.EnergyCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "✕",
                        color = DormTokens.TextSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DormTokens.NightBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "基础 (${BuildingType.BUILDABLE_BASIC.size})" to DormTokens.GoldYellow,
                        "道具 (${BuildingType.BUILDABLE_TECH.size})" to DormTokens.EnergyCyan
                    ).forEachIndexed { idx, (title, accent) ->
                        val active = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) DormTokens.CardElevated else Color.Transparent)
                                .clickable { selectedTab = idx }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                color = if (active) accent else DormTokens.TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 4 列纯图标紧致网格（点击看详情，再点直接建造）
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 186.dp)
                ) {
                    items(items) { type ->
                        val (cCost, eCost) = GameBalanceConfig.buildCost(type, 1, energyCostMult)
                        val atLimit = room.countType(type) >= type.maxPerRoom
                        val affordable = !atLimit && coins >= cCost && energy >= eCost
                        val isSelected = type == inspectedType
                        val costColor = when {
                            atLimit -> DormTokens.TextMuted
                            eCost > 0 && cCost == 0 -> DormTokens.EnergyCyan
                            else -> DormTokens.GoldYellow
                        }

                        Surface(
                            modifier = Modifier.clickable {
                                if (isSelected && affordable) {
                                    onBuild(type)
                                } else {
                                    inspectedType = type
                                }
                            },
                            color = if (isSelected) Color(0xFF2B2444) else DormTokens.CardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = when {
                                    isSelected -> DormTokens.GoldYellow
                                    affordable -> DormTokens.BorderAccent
                                    else -> DormTokens.BorderSubtle
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                BuildingIconBox(type = type, size = 34.dp)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = type.displayName,
                                    color = if (affordable) DormTokens.TextPrimary else DormTokens.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (atLimit) "已满" else buildingCostLabel(type, 1, energyCostMult),
                                    color = if (affordable) costColor else DormTokens.DangerCrimson,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 底部点击详情条：展示选中图标的功能说明 + 一键建造按钮
                Surface(
                    color = DormTokens.NightBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DormTokens.BorderAccent)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BuildingIconBox(type = inspectedType, size = 38.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${inspectedType.displayName} · $selCostStr",
                                color = DormTokens.GoldYellow,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Text(
                                text = inspectedType.shortDesc,
                                color = DormTokens.TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onBuild(inspectedType) },
                            enabled = selAffordable,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DormTokens.SafeGreen,
                                contentColor = Color(0xFF062511)
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("建造", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpgradeFeedbackBanner(text: String) {
    Surface(
        color = Color(0x284ADE80),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = DormTokens.SafeGreen,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun UpgradeBlockedHintPill(status: UpgradeStatus) {
    val isMax = status is UpgradeStatus.MaxLevel
    val accent = if (isMax) DormTokens.GoldYellow else DormTokens.DangerCrimson
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = status.reasonText(),
            color = accent,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun UpgradeBedDialog(
    room: RoomState,
    status: UpgradeStatus,
    feedbackText: String?,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit
) {
    val cur = GameBalanceConfig.bedDef(room.bedLevel)
    val next = if (room.bedLevel < 12) GameBalanceConfig.bedDef(room.bedLevel + 1) else null
    val nextEnergy = next?.energyCost ?: 0

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("${cur.name} (Lv.${room.bedLevel})", color = DormTokens.GoldYellow, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (feedbackText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeFeedbackBanner(feedbackText)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("当前产出：${cur.coinPerSec} 金币/秒", color = DormTokens.TextPrimary, fontSize = 13.sp)
                if (next != null) {
                    Text("下一级（${next.name}）：${next.coinPerSec} 金币/秒", color = DormTokens.SafeGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "升级费用：${next.coinCost} 金币" + if (nextEnergy > 0) " + $nextEnergy 电力" else "",
                        color = DormTokens.GoldYellow,
                        fontSize = 13.sp
                    )
                }
                if (!status.canUpgrade) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeBlockedHintPill(status)
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("升级完成且无法继续升级时将自动关闭", color = DormTokens.TextMuted, fontSize = 10.5.sp)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text("关闭", color = DormTokens.TextPrimary, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                    if (next != null) {
                        Button(
                            onClick = onUpgrade,
                            enabled = status.canUpgrade,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DormTokens.GoldYellow, contentColor = Color(0xFF1E1404))
                        ) {
                            Text("升级床铺", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun UpgradeDoorDialog(
    room: RoomState,
    doorMult: Float,
    status: UpgradeStatus,
    feedbackText: String?,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit
) {
    val cur = GameBalanceConfig.doorDef(room.door.level)
    val next = if (room.door.level < 12) GameBalanceConfig.doorDef(room.door.level + 1) else null
    val nextEnergy = next?.energyCost ?: 0

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.EnergyCyan.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("${cur.name} (Lv.${room.door.level})", color = DormTokens.EnergyCyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                if (feedbackText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeFeedbackBanner(feedbackText)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("当前血量：${room.door.hp.toInt()} / ${room.door.maxHp.toInt()}", color = DormTokens.TextPrimary, fontSize = 13.sp)
                if (next != null) {
                    val nextMaxHp = (next.maxHp * doorMult).toInt()
                    Text("下一级：${next.name} · $nextMaxHp 血量", color = DormTokens.SafeGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("升级效果：立即恢复 100% 满血", color = DormTokens.SafeGreen.copy(alpha = 0.85f), fontSize = 11.5.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "升级费用：${next.coinCost} 金币" + if (nextEnergy > 0) " + $nextEnergy 电力" else "",
                        color = DormTokens.GoldYellow,
                        fontSize = 13.sp
                    )
                }
                if (!status.canUpgrade) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeBlockedHintPill(status)
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("升级完成且无法继续升级时将自动关闭", color = DormTokens.TextMuted, fontSize = 10.5.sp)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text("关闭", color = DormTokens.TextPrimary, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                    if (next != null) {
                        Button(
                            onClick = onUpgrade,
                            enabled = status.canUpgrade,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DormTokens.SafeGreen, contentColor = Color(0xFF062511))
                        ) {
                            Text("升级回满血", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

internal fun buildingStatsSummary(type: BuildingType, level: Int): String {
    return when (type) {
        BuildingType.TURRET -> {
            val d = GameBalanceConfig.turretDef(level)
            "${d.name} · 伤害 ${d.damage.toInt()} · 射程 ${d.rangeTiles}格 · ${d.fireInterval}s/发"
        }
        BuildingType.GAME_CONSOLE -> {
            val d = GameBalanceConfig.consoleDef(level)
            "${d.name} · 产电 +${d.energyPerSec}/秒"
        }
        BuildingType.REPAIR_STATION -> {
            val d = GameBalanceConfig.repairDef(level)
            "${d.name} · 修门 +${(d.healPercentPerSec * 100).toInt()}%/秒"
        }
        BuildingType.COPPER_MINE -> {
            val d = GameBalanceConfig.mineDef(level)
            "${d.name} · 产金 +${d.coinPerSec}/秒"
        }
        else -> {
            val cd = GameBalanceConfig.TECH_DEFS[type]?.cooldownSec ?: 0f
            if (cd > 0f) "冷却 ${cd.toInt()}秒" else "被动持续生效"
        }
    }
}

@Composable
internal fun UpgradeBuildingDialog(
    building: com.mgss.haunteddorm.game.model.BuildingInstance,
    energyMult: Float,
    status: UpgradeStatus,
    feedbackText: String?,
    onUpgrade: () -> Unit,
    onSell: () -> Unit,
    onDismiss: () -> Unit
) {
    val canLevelUp = building.level < building.type.maxLevel
    val nextLv = building.level + 1

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BuildingIconBox(type = building.type, size = 34.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("${building.type.displayName} Lv.${building.level}", color = DormTokens.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                if (feedbackText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeFeedbackBanner(feedbackText)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(building.type.shortDesc, color = DormTokens.TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text("当前属性：${buildingStatsSummary(building.type, building.level)}", color = DormTokens.EnergyCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

                if (canLevelUp) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("下一级：${buildingStatsSummary(building.type, nextLv)}", color = DormTokens.SafeGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("升级费用：${buildingCostLabel(building.type, nextLv, energyMult)}", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                if (!status.canUpgrade) {
                    Spacer(modifier = Modifier.height(8.dp))
                    UpgradeBlockedHintPill(status)
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("升级完成且无法继续升级时将自动关闭", color = DormTokens.TextMuted, fontSize = 10.5.sp)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onSell,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        border = BorderStroke(1.dp, DormTokens.DangerCrimson)
                    ) {
                        Text("出售(50%)", color = DormTokens.DangerCrimson, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    if (canLevelUp) {
                        Button(
                            onClick = onUpgrade,
                            enabled = status.canUpgrade,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DormTokens.EnergyCyan, contentColor = Color(0xFF041C28))
                        ) {
                            Text("升级", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text("确定", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PauseModalDialog(
    state: GameState,
    metaStore: MetaProgressStore,
    soundSink: SoundSink,
    onAudioChanged: () -> Unit,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onQuit: () -> Unit
) {
    val sStrat = StrategyRegistry.getSurvivorStrategy(state.survivorStrategyId).displayName
    val gStrat = StrategyRegistry.getGhostStrategy(state.ghostStrategyId).displayName
    Dialog(onDismissRequest = onResume) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (state.isGhostPlayerMode) "猎梦模式 · 已暂停" else "对局已暂停",
                    color = DormTokens.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (state.isGhostPlayerMode) "对抗：$sStrat AI 舍友 · ${StrategyRegistry.getRulesPolicy(state.rulesPolicyId).displayName}"
                    else "当前策略：$sStrat vs $gStrat",
                    color = DormTokens.TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                if (state.isGhostPlayerMode) {
                    Text(
                        "点击宿舍狩猎 · 摇杆走位 · 回祭坛回血",
                        color = DormTokens.GhostAccent,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                AudioSettingsSection(
                    metaStore = metaStore,
                    soundSink = soundSink,
                    onAudioChanged = onAudioChanged
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DormTokens.SafeGreen, contentColor = Color(0xFF062511))
                ) {
                    Text("继续游戏", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onRestart, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("重新开始", color = DormTokens.TextPrimary, maxLines = 1, softWrap = false)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onQuit, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("返回大厅", color = DormTokens.DangerCrimson, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
internal fun MatchResultModalDialog(
    state: GameState,
    onPlayAgain: () -> Unit,
    onBackToLobby: () -> Unit
) {
    val won = state.phase == GamePhase.VICTORY
    val ghostMode = state.isGhostPlayerMode
    val totalSec = state.elapsedSeconds.toInt()
    val timeFmt = "%02d:%02d".format(totalSec / 60, totalSec % 60)
    val playerDmg = (state.player()?.totalDamageDealt ?: state.survivors.sumOf { it.totalDamageDealt }).toInt()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ghostMode) Color(0xF20A0810) else DormTokens.ModalBackdrop)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.2.dp, if (ghostMode || !won) DormTokens.DangerCrimson else DormTokens.GoldYellow.copy(alpha = 0.75f))
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val statusAccent = when {
                    ghostMode -> DormTokens.GhostAccent
                    won -> DormTokens.SafeGreen
                    else -> DormTokens.DangerCrimson
                }
                Surface(
                    color = statusAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(DormTokens.RadiusXl),
                    border = if (ghostMode) BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.75f)) else null
                ) {
                    Text(
                        text = when {
                            ghostMode -> if (won) "猎梦模式 · 狩猎通关" else "猎梦模式 · 狩猎终止"
                            won -> "守夜成功"
                            else -> "防线沦陷"
                        },
                        color = statusAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                if (ghostMode) {
                    Box(
                        modifier = Modifier
                            .size(91.dp)
                            .background(Brush.radialGradient(listOf(DormTokens.GhostSurface, Color.Transparent))),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.sprite_ghost),
                            contentDescription = "猎梦者",
                            modifier = Modifier.size(72.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                val title = if (ghostMode) {
                    if (won) "狩 猎 全 胜" else "狩 猎 失 败"
                } else if (won) "大 获 全 胜" else "挑 战 失 败"
                if (ghostMode) {
                    Text(
                        text = title,
                        style = TextStyle(
                            brush = Brush.verticalGradient(listOf(Color(0xFFFFBCCB), DormTokens.DangerCrimson)),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center
                        )
                    )
                } else {
                    Text(
                        text = title,
                        color = if (won) DormTokens.GoldYellow else DormTokens.DangerCrimson,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 3.sp
                    )
                }
                Spacer(modifier = Modifier.height(if (ghostMode) 8.dp else 4.dp))
                Text(
                    state.victoryReason,
                    color = DormTokens.TextSecondary,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultStatTile(
                            if (ghostMode) "狩猎耗时" else "存活时长", timeFmt,
                            DormTokens.TextPrimary, Modifier.weight(1f), ghostMode
                        )
                        ResultStatTile(
                            if (ghostMode) "最终等级" else "猛鬼最高",
                            "Lv.${if (ghostMode) state.ghost.level else state.ghost.maxLevelReached}",
                            if (ghostMode) DormTokens.GhostAccent else DormTokens.DangerCrimson,
                            Modifier.weight(1f), ghostMode
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultStatTile(
                            if (ghostMode) "累计破门" else "累计输出",
                            if (ghostMode) "${state.ghost.totalDoorsBroken} 扇" else "$playerDmg",
                            DormTokens.EnergyCyan, Modifier.weight(1f), ghostMode
                        )
                        val count = if (ghostMode) state.ghost.totalKills else state.aliveSurvivorsCount()
                        ResultStatTile(
                            if (ghostMode) "淘汰舍友" else "舍友存活", "$count / ${state.survivors.size}",
                            DormTokens.SafeGreen, Modifier.weight(1f), ghostMode
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = if (state.isSpectatorMode) DormTokens.CardElevated else DormTokens.GoldYellow.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (state.isSpectatorMode) DormTokens.BorderSubtle else DormTokens.GoldYellow.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.isSpectatorMode) {
                            Text("AI 观战模式不计入战绩与蜜獾币", color = DormTokens.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        } else {
                            if (ghostMode) {
                                Image(
                                    painter = painterResource(R.drawable.icon_honey_badger),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                "获得蜜獾币奖励",
                                color = DormTokens.TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "+${state.rewardCoinsGranted} 蜜獾币",
                                color = DormTokens.GoldYellow,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onBackToLobby,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(1.dp, DormTokens.BorderAccent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (ghostMode) DormTokens.CardElevated else Color.Transparent
                        )
                    ) {
                        Text("返回大厅", color = DormTokens.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    if (ghostMode) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.verticalGradient(listOf(DormTokens.GhostGradientTop, DormTokens.GhostGradientBottom)))
                                .clickable(role = Role.Button, onClick = onPlayAgain),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("再来一局", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else {
                        Button(
                            onClick = onPlayAgain,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DormTokens.SafeGreen, contentColor = Color(0xFF062511))
                        ) {
                            Text("再来一局", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ResultStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    ghostMode: Boolean = false
) {
    Surface(
        modifier = modifier,
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(vertical = if (ghostMode) 12.dp else 8.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (ghostMode) 4.dp else 0.dp)
        ) {
            Text(label, color = DormTokens.TextSecondary, fontSize = 11.sp)
            Text(value, color = valueColor, fontSize = if (ghostMode) 20.sp else 16.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
