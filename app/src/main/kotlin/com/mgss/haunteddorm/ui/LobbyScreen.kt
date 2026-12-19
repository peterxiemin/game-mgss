package com.mgss.haunteddorm.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Path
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
import kotlinx.coroutines.launch

internal data class PlayableCharacterDef(
    val index: Int,
    val name: String,
    val shortName: String,
    @param:DrawableRes val spriteRes: Int,
    val ringColor: Color
)

internal val PLAYABLE_CHARACTERS = listOf(
    PlayableCharacterDef(0, "学霸小绿", "小绿", R.drawable.lobby_hero_0, DormTokens.SafeGreen),
    PlayableCharacterDef(1, "双马尾", "双马尾", R.drawable.lobby_hero_1, Color(0xFFC084FC)),
    PlayableCharacterDef(2, "眼镜侠", "眼镜侠", R.drawable.lobby_hero_2, DormTokens.GoldYellow)
)
internal val GHOST_CHARACTER =
    PlayableCharacterDef(3, "猎梦者", "猎梦者", R.drawable.lobby_hero_ghost, Color(0xFFFF4D6D))

private val CoverGoldBright = Color(0xFFFFF4DE)
private val CoverGoldMid = Color(0xFFE7C178)
private val CoverGoldDeep = Color(0xFFAB7830)
private val CoverGlassBg = Color(0xBA0B0814)
private val CoverGlassBorder = Color(0x38FFFFFF)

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
    var prefer3D by remember(metaStore) { mutableStateOf(metaStore.prefer3DMode) }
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

    val heroMotion = rememberInfiniteTransition(label = "lobbyHeroMotion")
    val heroFloatY by heroMotion.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "heroFloatY"
    )
    val ringPulse by heroMotion.animateFloat(
        initialValue = 0.68f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ringPulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06040B))
    ) {
        // 1. 全屏 3D 渲染暗夜宿舍走廊主视觉（血月铁窗 · 猛鬼祭坛 · 门缝炮台）
        Image(
            painter = painterResource(R.drawable.lobby_bg_3d),
            contentDescription = "3D 暗夜宿舍走廊封面",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 分段氛围暗角：顶部确保标题清晰，中部完整露出猛鬼与血月铁窗，底部压暗衬托英雄与操作区
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xC205030A),
                        0.16f to Color(0x6605030A),
                        0.30f to Color(0x0D05030A),
                        0.52f to Color.Transparent,
                        0.68f to Color(0x5A06040C),
                        0.84f to Color(0xBC05030A),
                        1.0f to Color(0xE8040208)
                    )
                )
        )

        // 2. 右侧悬浮快捷功能栏（蜜獾商店 / 策略配置 / AI 观战）
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 10.dp)
                .offset(y = (-12).dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                rimColor = CoverGoldMid,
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
                iconRes = R.drawable.lobby_hero_ghost,
                label = "AI 观战",
                subTag = "倍速",
                rimColor = Color(0xFFFF4F6D),
                showRedDot = false,
                cropPortrait = true,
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    color = CoverGlassBg,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, CoverGlassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color(0x3338BDF8),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, DormTokens.EnergyCyan.copy(alpha = 0.8f))
                        ) {
                            Text(
                                "3D",
                                color = DormTokens.EnergyCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = "经典 16 异形房 · 胜 ${metaStore.gamesWon}/${metaStore.gamesPlayed}",
                            color = Color(0xFFE7E2F0),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(34.dp)
                            .clickable {
                                soundSink.play(SoundEffect.UI_CLICK)
                                showAudioDialog = true
                            },
                        color = CoverGlassBg,
                        shape = CircleShape,
                        border = BorderStroke(
                            1.1.dp,
                            if (audioBadgeMuted) Color(0xFFFF4D6D).copy(alpha = 0.78f)
                            else DormTokens.EnergyCyan.copy(alpha = 0.72f)
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = if (audioBadgeMuted) "🔇" else "🔊",
                                fontSize = 14.sp
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.clickable {
                            soundSink.play(SoundEffect.UI_CLICK)
                            showShopDialog = true
                        },
                        color = CoverGlassBg,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, CoverGoldMid.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(R.drawable.icon_honey_badger),
                                contentDescription = "蜜獾币",
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("蜜獾币 ", color = DormTokens.TextSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                            Text(
                                text = coins.toString(),
                                color = CoverGoldMid,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 暗黑写实 3D 浮雕金属标题组
            Lobby3DTitleLockup()

            Spacer(modifier = Modifier.height(6.dp))

            // 暗夜玻璃副标题徽章
            Surface(
                color = if (ghostSelected) Color(0xC2240A2E) else Color(0xB8180A14),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (ghostSelected) Color(0x90C084FC) else Color(0x78E63956))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (ghostSelected) Color(0xFFC084FC) else Color(0xFFFF4D6D))
                    )
                    Text(
                        text = if (ghostSelected) "猎梦模式 · 亲自扮演猛鬼" else "暗夜立体夜宿 · 生存策略版",
                        color = Color(0xFFF7E7EC),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (ghostSelected) Color(0xFFC084FC) else Color(0xFFFF4D6D))
                    )
                }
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
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier.clickable {
                    showUpdateDialog = true
                    if (updateState is UpdateCheckState.Idle) {
                        triggerManualCheck()
                    }
                },
                color = if (hasUpdateReady) Color(0xCC2C0B16) else Color(0x9E0D0A16),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = 0.9.dp,
                    color = if (hasUpdateReady) CoverGoldMid.copy(alpha = 0.85f) else CoverGlassBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasUpdateReady) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF4F6D))
                        )
                    }
                    Text(
                        text = pillLabel,
                        color = when {
                            hasUpdateReady -> CoverGoldMid
                            isCheckingUpdate -> DormTokens.EnergyCyan
                            else -> DormTokens.TextSecondary
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // 留白呼吸窗：完整露出后方血月铁窗与高耸猛鬼
            Spacer(modifier = Modifier.weight(1f))

            // 前景 3D 英雄聚光展示台（略收紧高度以同时完整露出后方祭坛血晶与高耸猛鬼）
            Box(
                modifier = Modifier
                    .width(216.dp)
                    .height(176.dp)
                    .offset(y = 6.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val footY = size.height * 0.89f
                    val glowCenter = Offset(center.x, footY)
                    drawOval(
                        brush = Brush.radialGradient(
                            listOf(
                                activeHero.ringColor.copy(alpha = 0.42f * ringPulse),
                                activeHero.ringColor.copy(alpha = 0.14f * ringPulse),
                                Color.Transparent
                            ),
                            center = glowCenter,
                            radius = size.width * 0.46f
                        ),
                        topLeft = Offset(size.width * 0.04f, size.height * 0.74f),
                        size = Size(size.width * 0.92f, size.height * 0.26f)
                    )
                    drawOval(
                        color = activeHero.ringColor.copy(alpha = 0.36f * ringPulse),
                        topLeft = Offset(size.width * 0.10f, size.height * 0.79f),
                        size = Size(size.width * 0.80f, size.height * 0.18f),
                        style = Stroke(width = 1.6f)
                    )
                    drawOval(
                        color = activeHero.ringColor.copy(alpha = 0.90f * ringPulse),
                        topLeft = Offset(size.width * 0.19f, size.height * 0.82f),
                        size = Size(size.width * 0.62f, size.height * 0.12f),
                        style = Stroke(width = 2.8f)
                    )
                    val beam = Path().apply {
                        moveTo(size.width * 0.25f, footY)
                        lineTo(size.width * 0.75f, footY)
                        lineTo(size.width * 0.66f, size.height * 0.12f)
                        lineTo(size.width * 0.34f, size.height * 0.12f)
                        close()
                    }
                    drawPath(
                        path = beam,
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.65f to activeHero.ringColor.copy(alpha = 0.05f * ringPulse),
                            1.0f to activeHero.ringColor.copy(alpha = 0.16f * ringPulse)
                        )
                    )
                }
                Image(
                    painter = painterResource(activeHero.spriteRes),
                    contentDescription = activeHero.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(if (ghostSelected) 172.dp else 164.dp)
                        .offset(y = (-6 + heroFloatY).dp)
                )
            }

            Surface(
                color = if (ghostSelected) DormTokens.GhostSurface.copy(alpha = 0.92f) else Color(0xCC0E0A18),
                shape = RoundedCornerShape(DormTokens.RadiusLg),
                border = BorderStroke(1.dp, activeHero.ringColor.copy(alpha = 0.75f))
            ) {
                Text(
                    text = if (ghostSelected) "猎梦者 · 玩家操控" else activeHero.name,
                    color = if (ghostSelected) DormTokens.GhostAccent else activeHero.ringColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.5.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 暗黑毛玻璃 3D 角色选择栏
            Surface(
                modifier = Modifier.widthIn(max = 312.dp).fillMaxWidth(),
                color = CoverGlassBg,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CoverGlassBorder)
            ) {
                Row(
                    modifier = Modifier.selectableGroup().padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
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
                        drawableRes = R.drawable.lobby_hero_ghost,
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

            Spacer(modifier = Modifier.height(7.dp))

            // 默认渲染视角切换胶囊
            Surface(
                color = CoverGlassBg,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CoverGlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(start = 11.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("默认渲染视角", color = DormTokens.TextSecondary, fontSize = 11.sp)
                    listOf(true to "3D 立体视角", false to "2D 经典").forEach { (value, label) ->
                        val selected = value == prefer3D
                        Surface(
                            onClick = {
                                soundSink.play(SoundEffect.UI_CLICK)
                                prefer3D = value
                                metaStore.prefer3DMode = value
                            },
                            color = if (selected) Color(0xFF1F6E8C) else Color.Transparent,
                            border = if (selected) BorderStroke(0.9.dp, DormTokens.EnergyCyan) else null,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                label,
                                color = if (selected) Color(0xFFEAFBFF) else DormTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 暗黑绯红金属立体主按钮：开始躺平 / 开始狩猎
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (ghostSelected) Color(0xFF3E0A48) else Color(0xFF3E0512))
                    .border(1.3.dp, CoverGoldMid.copy(alpha = 0.78f), RoundedCornerShape(16.dp))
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
                        .padding(bottom = 5.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.verticalGradient(
                                if (ghostSelected) listOf(Color(0xFFA032DB), Color(0xFF9F1B68), Color(0xFF5D0A3A))
                                else listOf(Color(0xFFD62246), Color(0xFF9E1130), Color(0xFF68081F))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                                )
                            )
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (ghostSelected) "开 始 狩 猎" else "开 始 躺 平",
                            style = TextStyle(
                                color = Color(0xFFFFF8EC),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 5.sp,
                                shadow = Shadow(color = Color(0xCC28020A), offset = Offset(0f, 3f), blurRadius = 5f)
                            )
                        )
                        Text(
                            text = if (ghostSelected) "猎梦模式 · 追杀 6 名 AI 舍友 · ${rulesPolicy.displayName}"
                            else "经典 6 人局 · 16 间异形宿舍 · ${rulesPolicy.displayName}",
                            color = Color(0xFFFAD3DA),
                            fontSize = 10.5.sp,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 底部策略展示快捷条
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showStrategyDialog = true },
                color = CoverGlassBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0x4DA78BFA))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ghostSelected) "对抗：${survivorStrat.displayName} · ${rulesPolicy.displayName}"
                        else "当前：${survivorStrat.displayName} vs ${ghostStrat.displayName}",
                        modifier = Modifier.weight(1f),
                        color = DormTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "配置策略 ›",
                        maxLines = 1,
                        softWrap = false,
                        color = Color(0xFFD8BFFF),
                        fontSize = 11.5.sp,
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
private fun Lobby3DTitleLockup() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color(0x36E61E4D),
                    0.48f to Color(0x14AB7830),
                    1.0f to Color.Transparent,
                    center = center,
                    radius = size.width * 0.48f
                )
            )
            listOf(size.height * 0.14f, size.height * 0.88f).forEach { lineY ->
                val halfSpan = size.width * 0.34f
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, CoverGoldMid.copy(alpha = 0.82f), Color.Transparent),
                        startX = center.x - halfSpan,
                        endX = center.x + halfSpan
                    ),
                    start = Offset(center.x - halfSpan, lineY),
                    end = Offset(center.x + halfSpan, lineY),
                    strokeWidth = 2.2f
                )
                val diamond = Path().apply {
                    moveTo(center.x, lineY - 5f)
                    lineTo(center.x + 6f, lineY)
                    lineTo(center.x, lineY + 5f)
                    lineTo(center.x - 6f, lineY)
                    close()
                }
                drawPath(diamond, color = Color(0xFFFF4D6D))
            }
        }
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "猛 鬼 宿 舍",
                color = Color(0xFF1F030A),
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 6.sp,
                modifier = Modifier.offset(x = 2.dp, y = 3.dp)
            )
            Text(
                text = "猛 鬼 宿 舍",
                style = TextStyle(
                    brush = Brush.verticalGradient(
                        listOf(CoverGoldBright, CoverGoldMid, CoverGoldDeep)
                    ),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                    shadow = Shadow(color = Color(0x99E61E4D), offset = Offset(0f, 0f), blurRadius = 18f)
                )
            )
        }
    }
}

@Composable
internal fun LobbySideActionBadge(
    @DrawableRes iconRes: Int,
    label: String,
    subTag: String,
    rimColor: Color,
    showRedDot: Boolean,
    cropPortrait: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                color = CoverGlassBg,
                border = BorderStroke(1.6.dp, rimColor.copy(alpha = 0.88f)),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = label,
                        contentScale = if (cropPortrait) ContentScale.Crop else ContentScale.Fit,
                        modifier = if (cropPortrait) Modifier.fillMaxSize().padding(3.dp) else Modifier.size(37.dp)
                    )
                }
            }
            if (showRedDot) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF405F))
                        .border(1.4.dp, Color.White, CircleShape)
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
                color = Color(0xFFEAE5F2),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 5f)
            )
        )
    }
}

@Composable
internal fun LobbyAvatarChoiceSlot(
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
                    .background(
                        Brush.verticalGradient(
                            if (selected) listOf(ringColor.copy(alpha = 0.28f), Color(0xFF151020))
                            else listOf(Color(0xFF1B1528), Color(0xFF0F0B18))
                        )
                    )
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) ringColor else ringColor.copy(alpha = 0.36f),
                        shape = shape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(3.dp)
                )
            }
            if (tag != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp),
                    color = Color(0xFFE61E4D),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.8.dp, CoverGoldMid)
                ) {
                    Text(
                        text = tag,
                        color = Color(0xFFFFF8EC),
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
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

