package com.mgss.haunteddorm.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mgss.haunteddorm.BuildConfig
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.HoneyBadgerUpgradeType
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.BgmTrack
import com.mgss.haunteddorm.game.engine.NoOpSoundSink
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.PlayerRole
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.ui.design.DormTokens
import com.mgss.haunteddorm.update.AppUpdater
import com.mgss.haunteddorm.update.InstallLaunchResult
import com.mgss.haunteddorm.update.ReleaseInfo
import com.mgss.haunteddorm.update.UpdateCheckState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private data class PlayableCharacterDef(
    val index: Int,
    val name: String,
    val shortName: String,
    @param:DrawableRes val spriteRes: Int,
    val ringColor: Color
)

private val PLAYABLE_CHARACTERS = listOf(
    PlayableCharacterDef(0, "学霸小绿", "小绿", R.drawable.sprite_survivor, DormTokens.SafeGreen),
    PlayableCharacterDef(1, "双马尾", "双马尾", R.drawable.sprite_survivor_2, Color(0xFFC084FC)),
    PlayableCharacterDef(2, "眼镜侠", "眼镜侠", R.drawable.sprite_survivor_3, DormTokens.GoldYellow)
)
private val GHOST_CHARACTER =
    PlayableCharacterDef(3, "猎梦者", "猎梦者", R.drawable.sprite_ghost, DormTokens.DangerCrimson)

@Composable
fun LobbyScreen(
    metaStore: MetaProgressStore,
    soundSink: SoundSink = NoOpSoundSink,
    onStartMatch: (MatchConfig) -> Unit
) {
    var coins by remember { mutableIntStateOf(metaStore.honeyBadgerCoins) }
    var selectedAvatar by remember { mutableIntStateOf(metaStore.selectedAvatarIndex) }
    var survivorStratId by remember { mutableStateOf(metaStore.selectedSurvivorStrategyId) }
    var ghostStratId by remember { mutableStateOf(metaStore.selectedGhostStrategyId) }
    var rulesPolicyId by remember { mutableStateOf(metaStore.selectedRulesPolicyId) }
    var shopRefreshTick by remember { mutableIntStateOf(0) }

    var showShopDialog by remember { mutableStateOf(false) }
    var showStrategyDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var audioBadgeMuted by remember {
        mutableStateOf(metaStore.isMuted || (!metaStore.isBgmEnabled && !metaStore.isSfxEnabled))
    }
    var selectedRole by remember { mutableStateOf(metaStore.selectedPlayerRole) }
    var updateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var needInstallPermissionHint by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        soundSink.setBgm(BgmTrack.LOBBY)
        soundSink.setTension(0f)
        if (updateState is UpdateCheckState.Idle) {
            val result = AppUpdater.checkForUpdate()
            if (result is UpdateCheckState.UpdateAvailable) {
                updateState = result
            }
        }
    }

    val triggerManualCheck: () -> Unit = {
        if (updateState !is UpdateCheckState.Checking && updateState !is UpdateCheckState.Downloading) {
            needInstallPermissionHint = false
            updateState = UpdateCheckState.Checking
            coroutineScope.launch {
                updateState = AppUpdater.checkForUpdate()
            }
        }
    }

    val triggerDownload: (ReleaseInfo) -> Unit = { release ->
        if (updateState !is UpdateCheckState.Downloading) {
            needInstallPermissionHint = false
            updateState = UpdateCheckState.Downloading(release, 0L, release.apkSizeBytes)
            coroutineScope.launch {
                val res = AppUpdater.downloadApk(context, release) { downloaded, total ->
                    updateState = UpdateCheckState.Downloading(release, downloaded, total)
                }
                res.onSuccess { file ->
                    updateState = UpdateCheckState.ReadyToInstall(release, file)
                    val launchRes = AppUpdater.launchApkInstall(context, file)
                    needInstallPermissionHint = (launchRes == InstallLaunchResult.NEED_PERMISSION)
                }.onFailure { err ->
                    updateState = UpdateCheckState.Error(
                        message = "下载失败：${err.localizedMessage ?: "请检查网络"}",
                        releaseUrl = release.htmlUrl.ifBlank { AppUpdater.releasesPageUrl }
                    )
                }
            }
        }
    }

    val survivorStrat = StrategyRegistry.getSurvivorStrategy(survivorStratId)
    val ghostStrat = StrategyRegistry.getGhostStrategy(ghostStratId)
    val rulesPolicy = StrategyRegistry.getRulesPolicy(rulesPolicyId)
    val ghostSelected = selectedRole == PlayerRole.GHOST
    val activeHero = if (ghostSelected) GHOST_CHARACTER else PLAYABLE_CHARACTERS[selectedAvatar]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
    ) {
        // 1. 全屏午夜血月宿舍主视觉插画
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
                        0.82f to Color(0xB8090612),
                        1.0f to Color(0xEC07050E)
                    )
                )
        )

        // 2. 右侧悬浮游戏图标栏（蜜獾商店 / 策略配置 / AI 观战）
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 12.dp)
                .offset(y = (-64).dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val hasAffordableUpgrade = remember(coins, shopRefreshTick) {
                HoneyBadgerUpgradeType.entries.any { type ->
                    val cost = type.costForNextLevel(metaStore.upgradeLevel(type))
                    cost != null && coins >= cost
                }
            }
            LobbySideActionBadge(
                iconRes = R.drawable.icon_honey_badger,
                label = "蜜獾商店",
                subTag = "强化",
                rimColor = DormTokens.GoldYellow,
                showRedDot = hasAffordableUpgrade,
                onClick = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    showShopDialog = true
                }
            )
            LobbySideActionBadge(
                iconRes = R.drawable.icon_strategy,
                label = "策略配置",
                subTag = survivorStrat.displayName.take(2),
                rimColor = DormTokens.EnergyCyan,
                showRedDot = false,
                onClick = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    showStrategyDialog = true
                }
            )
            LobbySideActionBadge(
                iconRes = R.drawable.sprite_ghost,
                label = "AI 观战",
                subTag = "倍速",
                rimColor = DormTokens.GhostPurple,
                showRedDot = false,
                onClick = {
                    onStartMatch(
                        MatchConfig(
                            isSpectatorMode = true,
                            playerAvatarIndex = selectedAvatar,
                            survivorStrategyId = survivorStratId,
                            ghostStrategyId = ghostStratId,
                            rulesPolicyId = rulesPolicyId
                        )
                    )
                }
            )
        }

        // 3. 主竖向大厅结构（遵守系统安全区）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部资源条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp),
                    color = Color(0xC8141022),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
                ) {
                    Text(
                        text = "经典 16 异形房 · 胜 ${metaStore.gamesWon}/${metaStore.gamesPlayed}",
                        color = DormTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(36.dp)
                            .clickable {
                                soundSink.play(SoundEffect.UI_CLICK)
                                showAudioDialog = true
                            },
                        color = Color(0xD8171326),
                        shape = CircleShape,
                        border = BorderStroke(
                            1.3.dp,
                            if (audioBadgeMuted) DormTokens.DangerCrimson.copy(alpha = 0.75f)
                            else DormTokens.EnergyCyan.copy(alpha = 0.75f)
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = if (audioBadgeMuted) "🔇" else "🔊",
                                fontSize = 15.sp
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.clickable {
                            soundSink.play(SoundEffect.UI_CLICK)
                            showShopDialog = true
                        },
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
                            Text("蜜獾币 ", color = DormTokens.TextSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                            Text(
                                text = coins.toString(),
                                color = DormTokens.GoldYellow,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 木质铁皮灯笼牌匾标题
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp),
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
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 3.sp,
                        modifier = Modifier.offset(x = 2.dp, y = 2.5.dp)
                    )
                    Text(
                        text = "猛 鬼 宿 舍",
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFFFFF8E1), Color(0xFFFFD54F), Color(0xFFFF8F00))
                            ),
                            fontSize = 31.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 3.sp,
                            shadow = Shadow(color = Color(0xCC000000), offset = Offset(0f, 3f), blurRadius = 6f)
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
                    text = if (ghostSelected) "猎梦模式 · 亲自扮演猛鬼" else "躺平发育 · 策略可定制版",
                    color = Color(0xFFFFE4E8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }

            val hasUpdateReady = updateState is UpdateCheckState.UpdateAvailable ||
                updateState is UpdateCheckState.ReadyToInstall
            val isCheckingUpdate = updateState is UpdateCheckState.Checking
            val pillLabel = when (val st = updateState) {
                is UpdateCheckState.UpdateAvailable -> "发现新版本 v${st.release.versionName} · 点击更新"
                is UpdateCheckState.ReadyToInstall -> "新版本 v${st.release.versionName} 已就绪 · 点击安装"
                is UpdateCheckState.Downloading -> "正在下载 v${st.release.versionName}..."
                is UpdateCheckState.Checking -> "v${BuildConfig.VERSION_NAME} · 检查更新中..."
                else -> "v${BuildConfig.VERSION_NAME} · 检查更新"
            }
            Surface(
                modifier = Modifier
                    .offset(y = (-2).dp)
                    .clickable {
                        showUpdateDialog = true
                        if (updateState is UpdateCheckState.Idle) {
                            triggerManualCheck()
                        }
                    },
                color = if (hasUpdateReady) Color(0xE0401222) else Color(0xC0141022),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasUpdateReady) DormTokens.GoldYellow else DormTokens.BorderAccent
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasUpdateReady) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(DormTokens.DangerCrimson)
                        )
                    }
                    Text(
                        text = pillLabel,
                        color = when {
                            hasUpdateReady -> DormTokens.GoldYellow
                            isCheckingUpdate -> DormTokens.EnergyCyan
                            else -> DormTokens.TextSecondary
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 聚光灯角色展示台
            Box(
                modifier = Modifier.size(132.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerBottom = Offset(center.x, size.height * 0.80f)
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(activeHero.ringColor.copy(alpha = 0.55f), Color.Transparent),
                            center = centerBottom,
                            radius = size.width * 0.48f
                        ),
                        topLeft = Offset(size.width * 0.08f, size.height * 0.64f),
                        size = Size(size.width * 0.84f, size.height * 0.30f)
                    )
                    drawOval(
                        color = activeHero.ringColor.copy(alpha = 0.85f),
                        topLeft = Offset(size.width * 0.16f, size.height * 0.69f),
                        size = Size(size.width * 0.68f, size.height * 0.20f),
                        style = Stroke(width = 3f)
                    )
                }
                Image(
                    painter = painterResource(activeHero.spriteRes),
                    contentDescription = activeHero.name,
                    modifier = Modifier
                        .size(if (ghostSelected) 122.dp else 106.dp)
                        .offset(y = (-10).dp)
                )
            }

            Surface(
                color = if (ghostSelected) DormTokens.GhostSurface.copy(alpha = 0.9f) else Color(0xD8171326),
                shape = RoundedCornerShape(DormTokens.RadiusLg),
                border = BorderStroke(1.dp, activeHero.ringColor.copy(alpha = 0.85f))
            ) {
                Text(
                    text = if (ghostSelected) "猎梦者 · 玩家操控" else activeHero.name,
                    color = if (ghostSelected) DormTokens.GhostAccent else activeHero.ringColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 角色选择栏
            Surface(
                modifier = Modifier.widthIn(max = 312.dp).fillMaxWidth(),
                color = Color(0xCC141022),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, DormTokens.BorderAccent)
            ) {
                Row(
                    modifier = Modifier.selectableGroup().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PLAYABLE_CHARACTERS.forEach { hero ->
                        val isSelected = !ghostSelected && hero.index == selectedAvatar
                        LobbyAvatarChoiceSlot(
                            drawableRes = hero.spriteRes,
                            label = hero.shortName,
                            ringColor = hero.ringColor,
                            selected = isSelected,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                soundSink.play(SoundEffect.UI_CLICK)
                                selectedRole = PlayerRole.SURVIVOR
                                selectedAvatar = hero.index
                                metaStore.selectedAvatarIndex = hero.index
                                metaStore.selectedPlayerRole = selectedRole
                            }
                        )
                    }
                    LobbyAvatarChoiceSlot(
                        drawableRes = R.drawable.sprite_ghost,
                        label = GHOST_CHARACTER.shortName,
                        ringColor = GHOST_CHARACTER.ringColor,
                        selected = ghostSelected,
                        modifier = Modifier.weight(1f),
                        tag = "猎梦",
                        onClick = {
                            soundSink.play(SoundEffect.UI_CLICK)
                            selectedRole = PlayerRole.GHOST
                            metaStore.selectedPlayerRole = selectedRole
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3D 立体主按钮：开始躺平
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF7B0C24))
                    .border(1.5.dp, DormTokens.GoldYellow.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
                    .clickable {
                        onStartMatch(
                            MatchConfig(
                                isSpectatorMode = false,
                                playerAvatarIndex = selectedAvatar,
                                survivorStrategyId = survivorStratId,
                                ghostStrategyId = ghostStratId,
                                rulesPolicyId = rulesPolicyId,
                                playerRole = selectedRole
                            )
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                if (ghostSelected) listOf(Color(0xFFB947F8), Color(0xFFD52476), Color(0xFF8F104D))
                                else listOf(Color(0xFFFF5C7A), Color(0xFFE61E4D), Color(0xFFB81139))
                            )
                        ),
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
                            text = if (ghostSelected) "开 始 狩 猎" else "开 始 躺 平",
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 4.sp,
                                shadow = Shadow(color = Color(0xAA3B0210), offset = Offset(0f, 3f), blurRadius = 4f)
                            )
                        )
                        Text(
                            text = if (ghostSelected) "猎梦模式 · 追杀 6 名 AI 舍友 · ${rulesPolicy.displayName}"
                            else "经典 6 人局 · 16 间异形宿舍 · ${rulesPolicy.displayName}",
                            color = Color(0xFFFFD8DF),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 底部策略展示 + 观战快捷条
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showStrategyDialog = true },
                color = Color(0xCC161226),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ghostSelected) "对抗：${survivorStrat.displayName} · ${rulesPolicy.displayName}"
                        else "当前：${survivorStrat.displayName} vs ${ghostStrat.displayName}",
                        modifier = Modifier.weight(1f),
                        color = DormTokens.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "配置策略 >",
                        maxLines = 1,
                        softWrap = false,
                        color = Color(0xFFDAB8FF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showShopDialog) {
        HoneyBadgerShopDialog(
            metaStore = metaStore,
            coins = coins,
            soundSink = soundSink,
            onPurchased = {
                coins = metaStore.honeyBadgerCoins
                shopRefreshTick++
            },
            onDismiss = { showShopDialog = false }
        )
    }

    if (showStrategyDialog) {
        StrategyConfigDialog(
            survivorId = survivorStratId,
            ghostId = ghostStratId,
            rulesId = rulesPolicyId,
            onSelectSurvivor = {
                survivorStratId = it
                metaStore.selectedSurvivorStrategyId = it
            },
            onSelectGhost = {
                ghostStratId = it
                metaStore.selectedGhostStrategyId = it
            },
            onSelectRules = {
                rulesPolicyId = it
                metaStore.selectedRulesPolicyId = it
            },
            onDismiss = { showStrategyDialog = false }
        )
    }

    if (showAudioDialog) {
        AudioSettingsDialog(
            metaStore = metaStore,
            soundSink = soundSink,
            onAudioChanged = {
                audioBadgeMuted = metaStore.isMuted || (!metaStore.isBgmEnabled && !metaStore.isSfxEnabled)
            },
            onDismiss = { showAudioDialog = false }
        )
    }

    if (showUpdateDialog) {
        AppUpdateDialog(
            state = updateState,
            needPermissionHint = needInstallPermissionHint,
            onCheckAgain = triggerManualCheck,
            onDownload = triggerDownload,
            onInstall = { file ->
                val res = AppUpdater.launchApkInstall(context, file)
                needInstallPermissionHint = (res == InstallLaunchResult.NEED_PERMISSION)
            },
            onOpenInstallPermission = {
                AppUpdater.openUnknownSourcesSettings(context)
            },
            onOpenInBrowser = { url ->
                AppUpdater.openUrlInBrowser(context, url)
            },
            onDismiss = { showUpdateDialog = false }
        )
    }
}

@Composable
private fun LobbySideActionBadge(
    @DrawableRes iconRes: Int,
    label: String,
    subTag: String,
    rimColor: Color,
    showRedDot: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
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
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.offset(x = 3.dp, y = (-2).dp)
                ) {
                    Text(
                        text = subTag,
                        style = TextStyle(
                            color = Color(0xFF0A0812),
                            fontSize = 8.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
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
private fun LobbyAvatarChoiceSlot(
    @DrawableRes drawableRes: Int,
    label: String,
    ringColor: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Box {
            val shape = RoundedCornerShape(DormTokens.RadiusMd)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(shape)
                    .background(if (selected) ringColor.copy(alpha = 0.24f) else DormTokens.CardSurface)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) ringColor else DormTokens.BorderAccent,
                        shape = shape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(0.8f)
                )
            }
            if (tag != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp),
                    color = DormTokens.DangerCrimson,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, DormTokens.GoldYellow)
                ) {
                    Text(
                        text = tag,
                        color = DormTokens.TextPrimary,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) ringColor else DormTokens.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun HoneyBadgerShopDialog(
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
private fun StrategyConfigDialog(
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
private fun StrategyOptionCard(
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
private fun AppUpdateDialog(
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
private fun ReleaseNotesCard(release: ReleaseInfo) {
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

private fun formatBytesMb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
