package com.mgss.haunteddorm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mgss.haunteddorm.BuildConfig
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.HoneyBadgerUpgradeType
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.ui.design.DormTokens
import com.mgss.haunteddorm.update.AppUpdater
import com.mgss.haunteddorm.update.ReleaseInfo
import com.mgss.haunteddorm.update.UpdateCheckState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun HoneyBadgerShopDialog(
    metaStore: MetaProgressStore,
    coins: Int,
    soundSink: SoundSink,
    onPurchased: () -> Unit,
    onDismiss: () -> Unit
) {
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var shouldAutoClose by remember { mutableStateOf(false) }

    LaunchedEffect(shouldAutoClose) {
        if (shouldAutoClose) {
            delay(800L)
            onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.icon_honey_badger),
                            contentDescription = "蜜獾商店",
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "蜜獾商店 · 永久强化",
                            color = DormTokens.GoldYellow,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "余 $coins",
                        color = DormTokens.GoldYellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                feedbackBanner?.let { msg ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x284ADE80),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            color = DormTokens.SafeGreen,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoneyBadgerUpgradeType.entries.forEach { type ->
                        val lv = metaStore.upgradeLevel(type)
                        val cost = type.costForNextLevel(lv)
                        Surface(
                            color = DormTokens.CardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DormTokens.BorderSubtle)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${type.title}  Lv.$lv/${type.maxLevel}", color = DormTokens.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(type.descPerLevel, color = DormTokens.TextSecondary, fontSize = 11.sp)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        if (metaStore.tryPurchaseUpgrade(type)) {
                                            val newLv = metaStore.upgradeLevel(type)
                                            soundSink.play(
                                                if (newLv >= type.maxLevel) SoundEffect.UPGRADE_MAX else SoundEffect.UPGRADE
                                            )
                                            onPurchased()
                                            val updatedCoins = metaStore.honeyBadgerCoins
                                            val anyStillAffordable = HoneyBadgerUpgradeType.entries.any { t ->
                                                val nextCost = t.costForNextLevel(metaStore.upgradeLevel(t))
                                                nextCost != null && updatedCoins >= nextCost
                                            }
                                            if (anyStillAffordable) {
                                                feedbackBanner = "✓ 强化成功：${type.title} Lv.$newLv"
                                            } else {
                                                feedbackBanner = "✓ 强化成功：${type.title} Lv.$newLv · 暂无可继续强化项，即将关闭"
                                                shouldAutoClose = true
                                            }
                                        }
                                    },
                                    enabled = !shouldAutoClose && cost != null && coins >= cost,
                                    modifier = Modifier.height(38.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = DormTokens.GoldYellow,
                                        contentColor = Color(0xFF1A1204)
                                    )
                                ) {
                                    Text(if (cost == null) "已满级" else "${cost}币", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DormTokens.BorderAccent)
                ) {
                    Text("关闭商店", color = DormTokens.TextPrimary, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
internal fun StrategyConfigDialog(
    survivorId: String,
    ghostId: String,
    rulesId: String,
    onSelectSurvivor: (String) -> Unit,
    onSelectGhost: (String) -> Unit,
    onSelectRules: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, DormTokens.EnergyCyan.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("可插拔策略配置", color = DormTokens.EnergyCyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "自由组合舍友、猛鬼策略与规则倍率，即时应用于下局",
                    color = DormTokens.TextSecondary,
                    fontSize = 11.5.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                Text("舍友 AI 策略（决定选房与建造）", color = DormTokens.SafeGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                StrategyRegistry.survivorStrategies.forEach { strat ->
                    StrategyOptionCard(
                        title = strat.displayName,
                        desc = strat.description,
                        selected = strat.id == survivorId,
                        accent = DormTokens.SafeGreen,
                        onClick = { onSelectSurvivor(strat.id) }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("猛鬼 AI 策略（决定目标与技能）", color = DormTokens.DangerCrimson, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                StrategyRegistry.ghostStrategies.forEach { strat ->
                    StrategyOptionCard(
                        title = strat.displayName,
                        desc = strat.description,
                        selected = strat.id == ghostId,
                        accent = DormTokens.DangerCrimson,
                        onClick = { onSelectGhost(strat.id) }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("全局规则政策", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                StrategyRegistry.rulesPolicies.forEach { policy ->
                    StrategyOptionCard(
                        title = policy.displayName,
                        desc = policy.description,
                        selected = policy.id == rulesId,
                        accent = DormTokens.GoldYellow,
                        onClick = { onSelectRules(policy.id) }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DormTokens.EnergyCyan, contentColor = Color(0xFF041C28))
                ) {
                    Text("保存并应用", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
internal fun StrategyOptionCard(
    title: String,
    desc: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = if (selected) accent.copy(alpha = 0.16f) else DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else DormTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, color = if (selected) accent else DormTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (selected) Text("已启用", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text(desc, color = DormTokens.TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun AppUpdateDialog(
    state: UpdateCheckState,
    needPermissionHint: Boolean,
    onCheckAgain: () -> Unit,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: (java.io.File) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val releaseUrl = when (state) {
        is UpdateCheckState.UpToDate -> state.releaseUrl
        is UpdateCheckState.UpdateAvailable -> state.release.htmlUrl.ifBlank { AppUpdater.releasesPageUrl }
        is UpdateCheckState.Downloading -> state.release.htmlUrl.ifBlank { AppUpdater.releasesPageUrl }
        is UpdateCheckState.ReadyToInstall -> state.release.htmlUrl.ifBlank { AppUpdater.releasesPageUrl }
        is UpdateCheckState.Error -> state.releaseUrl
        else -> AppUpdater.releasesPageUrl
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, DormTokens.EnergyCyan.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    text = "版本更新 · GitHub Releases",
                    color = DormTokens.EnergyCyan,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "当前版本：v${BuildConfig.VERSION_NAME}",
                    color = DormTokens.TextSecondary,
                    fontSize = 12.sp
                )
                if (BuildConfig.DEBUG) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = DormTokens.CardElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DormTokens.WarningAmber.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "当前为 Debug 调试版（包名已独立），安装 GitHub Releases 正式版将作为独立应用安装，不会覆盖调试版。",
                            color = DormTokens.WarningAmber,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                when (state) {
                    UpdateCheckState.Idle,
                    UpdateCheckState.Checking -> {
                        Text(
                            text = "正在连接 GitHub Releases 检查最新版本...",
                            color = DormTokens.TextPrimary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = DormTokens.EnergyCyan,
                            trackColor = DormTokens.CardElevated
                        )
                    }

                    is UpdateCheckState.UpToDate -> {
                        Surface(
                            color = DormTokens.CardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "当前已是最新版本 v${state.currentVersion}",
                                color = DormTokens.SafeGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }
                    }

                    is UpdateCheckState.UpdateAvailable -> {
                        ReleaseNotesCard(release = state.release)
                    }

                    is UpdateCheckState.Downloading -> {
                        val total = state.totalBytes
                        val downloaded = state.downloadedBytes
                        val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        Text(
                            text = "正在下载 v${state.release.versionName} (${formatBytesMb(downloaded)} / ${if (total > 0L) formatBytesMb(total) else "未知"})",
                            color = DormTokens.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (total > 0L) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = DormTokens.GoldYellow,
                                trackColor = DormTokens.CardElevated
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                color = DormTokens.GoldYellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = DormTokens.GoldYellow,
                                trackColor = DormTokens.CardElevated
                            )
                        }
                    }

                    is UpdateCheckState.ReadyToInstall -> {
                        Surface(
                            color = DormTokens.CardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.7f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "v${state.release.versionName} 安装包已下载完成",
                                    color = DormTokens.GoldYellow,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (needPermissionHint) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "请先在系统设置中允许「安装未知应用」，然后返回点击立即安装。",
                                        color = DormTokens.WarningAmber,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }

                    is UpdateCheckState.Error -> {
                        Surface(
                            color = DormTokens.CardElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = state.message,
                                color = DormTokens.DangerCrimson,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (state) {
                    is UpdateCheckState.UpdateAvailable -> {
                        if (!state.release.apkDownloadUrl.isNullOrBlank()) {
                            Button(
                                onClick = { onDownload(state.release) },
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DormTokens.GoldYellow,
                                    contentColor = Color(0xFF1A1204)
                                )
                            ) {
                                val sizeHint = if (state.release.apkSizeBytes > 0L) {
                                    " (${formatBytesMb(state.release.apkSizeBytes)})"
                                } else ""
                                Text(
                                    text = "立即下载更新$sizeHint",
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    is UpdateCheckState.ReadyToInstall -> {
                        if (needPermissionHint) {
                            Button(
                                onClick = onOpenInstallPermission,
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = DormTokens.WarningAmber,
                                    contentColor = Color(0xFF1A1204)
                                )
                            ) {
                                Text("前往授权安装权限", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Button(
                            onClick = { onInstall(state.apkFile) },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DormTokens.SafeGreen,
                                contentColor = Color(0xFF041C0F)
                            )
                        ) {
                            Text("立即安装", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    is UpdateCheckState.UpToDate,
                    is UpdateCheckState.Error -> {
                        Button(
                            onClick = onCheckAgain,
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DormTokens.EnergyCyan,
                                contentColor = Color(0xFF041C28)
                            )
                        ) {
                            Text("重新检查更新", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    else -> {}
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onOpenInBrowser(releaseUrl) },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DormTokens.BorderAccent),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text("浏览器查看", color = DormTokens.TextPrimary, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DormTokens.BorderSubtle),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text("关闭", color = DormTokens.TextSecondary, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReleaseNotesCard(release: ReleaseInfo) {
    Surface(
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "发现新版本：${release.releaseName} (v${release.versionName})",
                color = DormTokens.GoldYellow,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (release.apkFileName != null) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "安装包：${release.apkFileName} · ${formatBytesMb(release.apkSizeBytes)}",
                    color = DormTokens.TextSecondary,
                    fontSize = 11.sp
                )
            }
            if (release.releaseNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = release.releaseNotes,
                        color = DormTokens.TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }
    }
}

internal fun formatBytesMb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
