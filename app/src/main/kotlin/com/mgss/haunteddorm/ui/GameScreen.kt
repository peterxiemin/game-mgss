package com.mgss.haunteddorm.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.config.GameBalanceConfig
import com.mgss.haunteddorm.game.config.MetaProgressStore
import com.mgss.haunteddorm.game.engine.BgmTrack
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.GridPathfinder
import com.mgss.haunteddorm.game.engine.SoundEffect
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.engine.TensionCalculator
import com.mgss.haunteddorm.game.engine.UpgradeAdvisor
import com.mgss.haunteddorm.game.engine.UpgradeStatus
import com.mgss.haunteddorm.game.model.BuildingCategory
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostSkillType
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot

private sealed class ActiveInspector {
    data class BuildTile(val roomId: Int, val pos: GridPos) : ActiveInspector()
    data class UpgradeBed(val roomId: Int) : ActiveInspector()
    data class UpgradeDoor(val roomId: Int) : ActiveInspector()
    data class UpgradeBuilding(val roomId: Int, val pos: GridPos) : ActiveInspector()
}

@Composable
fun GameScreen(
    matchKey: Int,
    config: MatchConfig,
    metaStore: MetaProgressStore,
    soundSink: SoundSink,
    onPlayAgain: () -> Unit,
    onBackToLobby: () -> Unit
) {
    val bonuses = remember(matchKey) { metaStore.computeMetaBonuses() }
    val engine = remember(matchKey) { GameEngine(config = config, metaBonuses = bonuses, soundSink = soundSink) }
    val state = engine.state
    val atlas = rememberDormSpriteAtlas()
    val camera = remember(matchKey) {
        CameraController(state.mapWidth, state.mapHeight).apply {
            if (state.isGhostPlayerMode) isFollowingPlayer = false
        }
    }

    var renderTick by remember(matchKey) { mutableIntStateOf(0) }
    var hudTick by remember(matchKey) { mutableIntStateOf(0) }
    var animTime by remember(matchKey) { mutableFloatStateOf(0f) }
    var selectedTile by remember(matchKey) { mutableStateOf<GridPos?>(null) }
    var inspector by remember(matchKey) { mutableStateOf<ActiveInspector?>(null) }
    var upgradeDialogFeedback by remember(matchKey, inspector) { mutableStateOf<String?>(null) }
    var inspectedBuildType by remember(matchKey) { mutableStateOf(BuildingType.TURRET) }
    var watchedSurvivorId by remember(matchKey) { mutableStateOf(state.survivors.firstOrNull()?.id) }
    var showPauseDialog by remember(matchKey) { mutableStateOf(false) }
    var showHelpDialog by remember(matchKey) { mutableStateOf(false) }
    var pausedBeforeHelp by remember(matchKey) { mutableStateOf(false) }
    var isMuted by remember {
        mutableStateOf(soundSink.isMuted || (!soundSink.isBgmEnabled && !soundSink.isSfxEnabled))
    }
    var rewardRecorded by remember(matchKey) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val pressedKeys = remember(matchKey) { mutableSetOf<Key>() }

    fun clearGhostMovement() {
        if (state.isGhostPlayerMode) {
            pressedKeys.clear()
            engine.setJoystick(0f, 0f)
        }
    }

    BackHandler {
        when {
            showHelpDialog -> {
                showHelpDialog = false
                state.isPaused = pausedBeforeHelp
                hudTick++
            }
            inspector != null -> {
                inspector = null
                selectedTile = null
            }
            state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT -> onBackToLobby()
            showPauseDialog -> {
                state.isPaused = false
                showPauseDialog = false
                hudTick++
            }
            else -> {
                clearGhostMovement()
                state.isPaused = true
                showPauseDialog = true
                hudTick++
            }
        }
    }

    LaunchedEffect(matchKey) {
        focusRequester.requestFocus()
        soundSink.setBgm(BgmTrack.BATTLE)
        soundSink.setTension(0f)
    }

    // 切后台自动暂停，防止状态推进失真并同步暂停音频
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, matchKey) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    soundSink.onAppPause()
                    if (state.phase == GamePhase.COUNTDOWN || state.phase == GamePhase.PLAYING) {
                        clearGhostMovement()
                        state.isPaused = true
                        showPauseDialog = true
                        hudTick++
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    soundSink.onAppResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 60fps 主游戏循环（仅驱动 Canvas 重绘；HUD 低频同步以免全树 60fps 重组）
    LaunchedEffect(matchKey) {
        var lastNs = 0L
        var hudAccum = 0f
        var prevPhase = state.phase
        var prevSleeping = state.player()?.isSleeping == true
        var prevEmptyRoomId = engine.getPlayerCurrentEmptyRoom()?.id
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    engine.step(dt)
                    animTime += dt
                    hudAccum += dt
                    if (state.isGhostPlayerMode && prevPhase == GamePhase.COUNTDOWN && state.phase == GamePhase.PLAYING) {
                        camera.isFollowingGhost = true
                        camera.centerOnWorld(state.ghost.x, state.ghost.y)
                    }
                    if (camera.isFollowingGhost && state.phase == GamePhase.PLAYING) {
                        camera.smoothFollowWorld(state.ghost.x, state.ghost.y, dt, responsiveness = 9.0f)
                    } else if (camera.isFollowingPlayer) {
                        val player = state.player()
                        if (player != null && !player.isSleeping && player.isAlive) {
                            camera.smoothFollowWorld(player.x, player.y, dt, responsiveness = 10.5f)
                        }
                    }
                    if (state.isGhostPlayerMode) {
                        if (camera.isFollowingGhost) soundSink.updateListener(state.ghost.x, state.ghost.y)
                        else soundSink.updateListener(camera.centerWorldX(), camera.centerWorldY())
                    }
                    if (!rewardRecorded && (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT)) {
                        rewardRecorded = true
                        if (!state.isSpectatorMode) {
                            metaStore.recordMatchResult(
                                won = state.phase == GamePhase.VICTORY,
                                rewardCoins = state.rewardCoinsGranted
                            )
                        }
                        hudTick++
                    }
                    val curSleeping = state.player()?.isSleeping == true
                    val curEmptyId = if (!curSleeping) engine.getPlayerCurrentEmptyRoom()?.id else null
                    if (hudAccum >= 0.15f || state.phase != prevPhase || curSleeping != prevSleeping || curEmptyId != prevEmptyRoomId) {
                        hudAccum = 0f
                        prevPhase = state.phase
                        prevSleeping = curSleeping
                        prevEmptyRoomId = curEmptyId

                        if (!state.isGhostPlayerMode) {
                            val p = state.player()
                            if (camera.isFollowingPlayer && p != null && p.isAlive && !p.isSleeping) {
                                soundSink.updateListener(p.x, p.y)
                            } else {
                                soundSink.updateListener(camera.centerWorldX(), camera.centerWorldY())
                            }
                        }
                        soundSink.setTension(TensionCalculator.compute(state, watchedSurvivorId))

                        hudTick++
                    }
                    renderTick++
                }
                lastNs = frameNs
            }
        }
    }

    // 仅按 ~7Hz 或玩家操作时同步 HUD，避免每帧触发全树重组
    @Suppress("UNUSED_VARIABLE")
    val hudSync = hudTick

    val player = state.player()
    val playerRoom = state.roomById(player?.roomId)
    val emptyRoomUnderPlayer = if (player != null && !player.isSleeping) engine.getPlayerCurrentEmptyRoom() else null
    val previewRange: Pair<GridPos, Float>? = when (val active = inspector) {
        is ActiveInspector.BuildTile -> {
            val r = state.roomById(active.roomId)
            val tiles = previewRangeTilesFor(inspectedBuildType, 1, r)
            if (tiles > 0f) active.pos to tiles else null
        }
        is ActiveInspector.UpgradeBuilding -> {
            val r = state.roomById(active.roomId)
            val b = r?.buildingAt(active.pos)
            val tiles = if (b != null) previewRangeTilesFor(b.type, b.level, r) else 0f
            if (tiles > 0f) active.pos to tiles else null
        }
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val key = keyEvent.key
                val isMoveKey = key == Key.W || key == Key.DirectionUp ||
                    key == Key.S || key == Key.DirectionDown ||
                    key == Key.A || key == Key.DirectionLeft ||
                    key == Key.D || key == Key.DirectionRight
                if (isMoveKey) {
                    if (keyEvent.type == KeyEventType.KeyDown) pressedKeys.add(key)
                    else if (keyEvent.type == KeyEventType.KeyUp) pressedKeys.remove(key)
                    val dx = (if (Key.D in pressedKeys || Key.DirectionRight in pressedKeys) 1f else 0f) -
                        (if (Key.A in pressedKeys || Key.DirectionLeft in pressedKeys) 1f else 0f)
                    val dy = (if (Key.S in pressedKeys || Key.DirectionDown in pressedKeys) 1f else 0f) -
                        (if (Key.W in pressedKeys || Key.DirectionUp in pressedKeys) 1f else 0f)
                    if (!state.isGhostPlayerMode && (dx != 0f || dy != 0f)) {
                        camera.isFollowingGhost = false
                        camera.isFollowingPlayer = true
                    }
                    engine.setJoystick(dx, dy)
                    return@onPreviewKeyEvent true
                }
                if (keyEvent.type == KeyEventType.KeyDown && (key == Key.Spacebar || key == Key.Enter)) {
                    if (engine.enterBedInCurrentRoom()) {
                        val r = engine.state.roomById(state.player()?.roomId)
                        if (r != null) {
                            camera.isFollowingPlayer = false
                            camera.centerOnWorld(r.centerX, r.centerY)
                        }
                        selectedTile = null
                        hudTick++
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
    ) {
        // 1. 全屏可平移、双指捏合/滚轮缩放、点击建造的 60fps 游戏大地图画布
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { sz ->
                    val focusX = player?.x ?: (state.mapWidth / 2f)
                    val focusY = player?.y ?: (state.mapHeight / 3f)
                    camera.updateViewport(sz.width.toFloat(), sz.height.toFloat(), focusX, focusY)
                }
                .pointerInput(matchKey) {
                    detectTransformGestures { centroid, pan, zoomChange, _ ->
                        if (pan.x != 0f || pan.y != 0f) {
                            camera.panBy(pan.x, pan.y)
                        }
                        if (zoomChange != 1f) {
                            camera.zoomBy(zoomChange, centroid.x, centroid.y)
                        }
                    }
                }
                .pointerInput(matchKey) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val change = event.changes.firstOrNull() ?: continue
                                val scrollY = change.scrollDelta.y
                                if (scrollY != 0f) {
                                    val factor = if (scrollY < 0f) 1.14f else 0.88f
                                    camera.zoomBy(factor, change.position.x, change.position.y)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
                .pointerInput(matchKey) {
                    detectTapGestures { tap ->
                        if (state.isGhostPlayerMode) {
                            if (state.phase != GamePhase.PLAYING) return@detectTapGestures
                            val doorRoom = state.rooms.asSequence()
                                .filter { room -> state.survivors.any { it.id == room.ownerSurvivorId && it.isAlive } }
                                .map { it to (tap - doorScreenCenter(it.door, camera)).getDistance() }
                                .filter { (_, distance) -> distance <= camera.tilePx * 1.15f }
                                .minByOrNull { (_, distance) -> distance }
                                ?.first
                            val room = doorRoom ?: camera.screenToTile(tap.x, tap.y)?.let { tappedTile ->
                                state.rooms.firstOrNull { r ->
                                    r.door.outsidePos == tappedTile &&
                                        state.survivors.any { it.id == r.ownerSurvivorId && it.isAlive }
                                } ?: GridPathfinder.findRoomAt(state, tappedTile)
                            }
                            if (room != null) {
                                val accepted = engine.commandGhostAttackRoom(room.id)
                                soundSink.play(if (accepted) SoundEffect.UI_CLICK else SoundEffect.UI_DENY)
                                hudTick++
                            }
                            return@detectTapGestures
                        }

                        val tilePos = camera.screenToTile(tap.x, tap.y) ?: return@detectTapGestures
                        if (state.isSpectatorMode) {
                            val tappedRoom = GridPathfinder.findRoomAt(state, tilePos)
                            val ownerId = tappedRoom?.ownerSurvivorId
                            if (ownerId != null) {
                                watchedSurvivorId = ownerId
                                hudTick++
                            }
                            return@detectTapGestures
                        }

                        // 方案A：找房阶段仅使用方向移动，不再误导显示选中黄框
                        val p = state.player()
                        if (p == null || !p.isAlive || !p.isSleeping) {
                            inspector = null
                            selectedTile = null
                            return@detectTapGestures
                        }

                        selectedTile = tilePos

                        // 已在宿舍中躺平：优先精确屏幕坐标命中门扇与床位，其次命中室内格子
                        val ownedRoom = state.roomById(p.roomId)
                        if (ownedRoom != null) {
                            val doorCenter = doorScreenCenter(ownedRoom.door, camera)
                            val isDirectDoorHit = !ownedRoom.door.isBroken &&
                                hypot(tap.x - doorCenter.x, tap.y - doorCenter.y) <= camera.tilePx * 0.72f
                            val isDoorTile = tilePos == ownedRoom.door.insidePos || tilePos == ownedRoom.door.outsidePos
                            val bedCenter = Offset(
                                camera.offsetX + (ownedRoom.bedPos.x + 0.5f) * camera.tilePx,
                                camera.offsetY + (ownedRoom.bedPos.y + 0.5f) * camera.tilePx
                            )
                            val isBedHit = tilePos == ownedRoom.bedPos ||
                                hypot(tap.x - bedCenter.x, tap.y - bedCenter.y) <= camera.tilePx * 0.52f
                            when {
                                isDirectDoorHit -> {
                                    soundSink.play(SoundEffect.UI_CLICK)
                                    inspector = ActiveInspector.UpgradeDoor(ownedRoom.id)
                                }
                                isBedHit -> {
                                    soundSink.play(SoundEffect.UI_CLICK)
                                    inspector = ActiveInspector.UpgradeBed(ownedRoom.id)
                                }
                                isDoorTile -> {
                                    soundSink.play(SoundEffect.UI_CLICK)
                                    inspector = ActiveInspector.UpgradeDoor(ownedRoom.id)
                                }
                                tilePos in ownedRoom.floorTiles -> {
                                    soundSink.play(SoundEffect.UI_CLICK)
                                    val existing = ownedRoom.buildingAt(tilePos)
                                    inspector = if (existing != null) {
                                        ActiveInspector.UpgradeBuilding(ownedRoom.id, tilePos)
                                    } else {
                                        ActiveInspector.BuildTile(ownedRoom.id, tilePos)
                                    }
                                }
                                else -> {
                                    inspector = null
                                    selectedTile = null
                                }
                            }
                        }
                    }
                }
        ) {
            @Suppress("UNUSED_VARIABLE")
            val canvasFrame = renderTick
            renderDormWorld(
                state = state,
                camera = camera,
                atlas = atlas,
                selectedTile = selectedTile,
                animTimeSec = animTime,
                previewRangeCenter = previewRange?.first,
                previewRangeTiles = previewRange?.second ?: 0f,
                watchedSurvivorId = watchedSurvivorId,
                energyCostMult = bonuses.energyCostMultiplier
            )
        }

        // 2. 顶部极简图标 HUD + 单行轻提示 + 右上真实异形小地图
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            LiveGameHudBar(
                tick = hudTick,
                state = state,
                watchedSurvivorId = watchedSurvivorId,
                isMuted = isMuted,
                onToggleSpeed = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    state.speedMultiplier = when (state.speedMultiplier) {
                        1 -> 2
                        2 -> 3
                        else -> 1
                    }
                    hudTick++
                },
                onToggleMute = {
                    val nextMuted = !isMuted
                    isMuted = nextMuted
                    soundSink.isMuted = nextMuted
                    metaStore.isMuted = nextMuted
                    if (!nextMuted) {
                        if (!metaStore.isBgmEnabled && !metaStore.isSfxEnabled) {
                            metaStore.isBgmEnabled = true
                            metaStore.isSfxEnabled = true
                            soundSink.isBgmEnabled = true
                            soundSink.isSfxEnabled = true
                        }
                        soundSink.play(SoundEffect.UI_CLICK)
                    }
                    hudTick++
                },
                onShowHelp = {
                    clearGhostMovement()
                    soundSink.play(SoundEffect.UI_CLICK)
                    pausedBeforeHelp = state.isPaused
                    state.isPaused = true
                    showHelpDialog = true
                    hudTick++
                },
                onPause = {
                    clearGhostMovement()
                    soundSink.play(SoundEffect.UI_CLICK)
                    state.isPaused = true
                    showPauseDialog = true
                    hudTick++
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    val latestAlert = state.alerts.lastOrNull()
                    val huntHint = if (state.isGhostPlayerMode) ghostHuntHint(state) else null
                    if (latestAlert != null || huntHint != null) {
                        val danger = latestAlert?.isDanger ?: (state.ghost.state == GhostState.ATTACKING_DOOR ||
                            state.ghost.stunTimer > 0f || state.ghost.rootTimer > 0f)
                        Surface(
                            color = (if (danger) DormTokens.DangerCrimson else DormTokens.CardSurface).copy(alpha = 0.84f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (danger) Color(0xFFFF8FA3) else DormTokens.BorderAccent.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = latestAlert?.message ?: huntHint.orEmpty(),
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (state.isGhostPlayerMode) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    } else if (player != null && player.isAlive && player.isSleeping && playerRoom != null && !state.isSpectatorMode) {
                        val upgradeHints = UpgradeAdvisor.summarizeRoomUpgradeable(
                            room = playerRoom,
                            coins = player.coins,
                            energy = player.energy,
                            energyMult = bonuses.energyCostMultiplier
                        )
                        if (upgradeHints.isNotEmpty()) {
                            Surface(
                                color = Color(0xD80D2B1B),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.75f))
                            ) {
                                Text(
                                    text = "⬆ 可升级：${upgradeHints.joinToString(" · ")}",
                                    color = DormTokens.SafeGreen,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                InteractiveMiniMap(
                    tick = renderTick,
                    state = state,
                    camera = camera,
                    onJump = { nx, ny -> camera.jumpFromMiniMap(nx, ny) }
                )
            }
        }

        // 3. 底部摇杆（仅方向移动）+ 右侧紧凑图标按钮组（缩放 +/- · 上床/维修/回房/追鬼）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            if (state.isGhostPlayerMode && state.phase == GamePhase.PLAYING) {
                Column(
                    modifier = Modifier.align(Alignment.BottomStart),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    VirtualJoystick(
                        ghostMode = true,
                        onMove = { dx, dy -> engine.setJoystick(dx, dy) }
                    )
                    Text(
                        text = "摇杆走位 / 点门自动进攻",
                        color = DormTokens.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = DormTokens.SpaceXs)
                    )
                }
            } else if (player != null && player.isAlive && !player.isSleeping && !state.isSpectatorMode) {
                VirtualJoystick(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 6.dp, bottom = 10.dp),
                    onMove = { dx, dy ->
                        if (abs(dx) > 0.05f || abs(dy) > 0.05f) {
                            camera.isFollowingGhost = false
                            camera.isFollowingPlayer = true
                        }
                        engine.setJoystick(dx, dy)
                    }
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                // 画面缩放胶囊条（减号 · 百分比 · 加号）
                Surface(
                    color = DormTokens.CardElevated.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.2.dp, DormTokens.BorderAccent)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { camera.zoomCentered(0.82f) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "－",
                                fontSize = 16.sp,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                            )
                        }
                        Text(
                            text = "${(camera.zoom * 100).toInt()}%",
                            fontSize = 10.sp,
                            color = DormTokens.TextSecondary,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { camera.zoomCentered(1.22f) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "＋",
                                fontSize = 16.sp,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                            )
                        }
                    }
                }

                if (state.isGhostPlayerMode) {
                    GhostActionDock(
                        tick = hudTick,
                        state = state,
                        isFollowing = camera.isFollowingGhost,
                        onSkill = { skill ->
                            engine.tryUsePlayerGhostSkill(skill)
                            hudTick++
                        },
                        onRetreat = {
                            if (!engine.commandGhostRetreat()) soundSink.play(SoundEffect.UI_DENY)
                            hudTick++
                        },
                        onFollow = {
                            soundSink.play(SoundEffect.UI_CLICK)
                            camera.isFollowingGhost = !camera.isFollowingGhost
                            if (camera.isFollowingGhost) camera.centerOnWorld(state.ghost.x, state.ghost.y)
                        }
                    )
                } else if (player != null && player.isAlive && !player.isSleeping && !state.isSpectatorMode) {
                    val canSleep = emptyRoomUnderPlayer != null
                    DockIconTile(
                        iconRes = R.drawable.icon_action_sleep,
                        contentDesc = "上床睡觉",
                        badge = if (canSleep) "上床" else "进房",
                        bgColor = if (canSleep) Color(0xEC11301D) else DormTokens.CardElevated.copy(alpha = 0.88f),
                        borderColor = if (canSleep) DormTokens.SafeGreen else DormTokens.BorderSubtle,
                        badgeColor = if (canSleep) DormTokens.SafeGreen else DormTokens.TextMuted,
                        enabled = canSleep,
                        width = 60.dp,
                        height = 60.dp,
                        onClick = {
                            if (engine.enterBedInCurrentRoom()) {
                                val r = engine.state.roomById(player.roomId)
                                if (r != null) {
                                    camera.isFollowingPlayer = false
                                    camera.centerOnWorld(r.centerX, r.centerY)
                                }
                                selectedTile = null
                                hudTick++
                            }
                        }
                    )
                } else {
                    if (player != null && playerRoom != null && player.isAlive && !state.isSpectatorMode) {
                        val cd = player.repairSkillCooldown
                        val ready = cd <= 0f
                        DockIconTile(
                            iconRes = R.drawable.icon_action_repair,
                            contentDesc = "应急维修",
                            badge = if (ready) "就绪" else "${cd.toInt()}s",
                            bgColor = if (ready) Color(0xEC11301D) else DormTokens.CardElevated.copy(alpha = 0.90f),
                            borderColor = if (ready) DormTokens.SafeGreen else DormTokens.BorderSubtle,
                            badgeColor = if (ready) DormTokens.SafeGreen else DormTokens.TextSecondary,
                            enabled = ready,
                            onClick = {
                                if (engine.tryUseEmergencyRepair(playerRoom.id)) hudTick++
                            }
                        )
                        DockIconTile(
                            iconRes = R.drawable.icon_action_home,
                            contentDesc = "回到房间",
                            badge = playerRoom.label,
                            bgColor = DormTokens.CardElevated.copy(alpha = 0.92f),
                            borderColor = DormTokens.BorderAccent,
                            onClick = {
                                camera.isFollowingGhost = false
                                camera.isFollowingPlayer = false
                                camera.centerOnWorld(playerRoom.centerX, playerRoom.centerY)
                            }
                        )
                    }

                    DockIconTile(
                        iconRes = R.drawable.icon_action_ghost,
                        contentDesc = "追踪猛鬼",
                        badge = "L${state.ghost.level}",
                        bgColor = if (camera.isFollowingGhost) Color(0xEE451328) else DormTokens.CardElevated.copy(alpha = 0.92f),
                        borderColor = DormTokens.DangerCrimson.copy(alpha = if (camera.isFollowingGhost) 1f else 0.72f),
                        onClick = {
                            camera.isFollowingPlayer = false
                            camera.isFollowingGhost = !camera.isFollowingGhost
                            if (camera.isFollowingGhost) {
                                camera.centerOnWorld(state.ghost.x, state.ghost.y)
                            }
                        }
                    )
                }
            }
        }

        // 4. 空地建造面板 / 床门建筑升级弹窗
        when (val active = inspector) {
            is ActiveInspector.BuildTile -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room != null && owner != null && owner.isAlive) {
                    BuildFacilitySheet(
                        room = room,
                        coins = owner.coins.toInt(),
                        energy = owner.energy.toInt(),
                        energyCostMult = bonuses.energyCostMultiplier,
                        onInspectedTypeChange = { inspectedBuildType = it },
                        onBuild = { type ->
                            if (engine.tryBuild(room.id, type, active.pos)) {
                                inspector = null
                                selectedTile = null
                                hudTick++
                            } else {
                                soundSink.play(SoundEffect.UI_DENY)
                            }
                        },
                        onDismiss = {
                            inspector = null
                            selectedTile = null
                        }
                    )
                }
            }

            is ActiveInspector.UpgradeBed -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room != null && owner != null && owner.isAlive) {
                    val status = UpgradeAdvisor.checkBed(room, owner.coins, owner.energy)
                    UpgradeBedDialog(
                        room = room,
                        status = status,
                        feedbackText = upgradeDialogFeedback,
                        onUpgrade = {
                            if (engine.tryUpgradeBed(room.id)) {
                                hudTick++
                                val after = UpgradeAdvisor.checkBed(room, owner.coins, owner.energy)
                                if (!after.canUpgrade) {
                                    inspector = null
                                    selectedTile = null
                                    upgradeDialogFeedback = null
                                } else {
                                    val curDef = GameBalanceConfig.bedDef(room.bedLevel)
                                    upgradeDialogFeedback = "✓ 已升至 Lv.${room.bedLevel}（${curDef.name}）· 可继续升级"
                                }
                            }
                        },
                        onDismiss = {
                            inspector = null
                            selectedTile = null
                            upgradeDialogFeedback = null
                        }
                    )
                }
            }

            is ActiveInspector.UpgradeDoor -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room != null && owner != null && owner.isAlive) {
                    if (room.door.isBroken) {
                        LaunchedEffect(active) {
                            inspector = null
                            selectedTile = null
                            upgradeDialogFeedback = null
                        }
                    } else {
                        val status = UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy)
                        UpgradeDoorDialog(
                            room = room,
                            doorMult = bonuses.doorHpMultiplier,
                            status = status,
                            feedbackText = upgradeDialogFeedback,
                            onUpgrade = {
                                if (engine.tryUpgradeDoor(room.id)) {
                                    hudTick++
                                    val after = UpgradeAdvisor.checkDoor(room, owner.coins, owner.energy)
                                    if (!after.canUpgrade) {
                                        inspector = null
                                        selectedTile = null
                                        upgradeDialogFeedback = null
                                    } else {
                                        upgradeDialogFeedback = "✓ 已升至 Lv.${room.door.level}（已回满血）· 可继续升级"
                                    }
                                }
                            },
                            onDismiss = {
                                inspector = null
                                selectedTile = null
                                upgradeDialogFeedback = null
                            }
                        )
                    }
                }
            }

            is ActiveInspector.UpgradeBuilding -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                val building = room?.buildingAt(active.pos)
                if (room != null && owner != null && owner.isAlive && building != null) {
                    val status = UpgradeAdvisor.checkBuilding(room, building, owner.coins, owner.energy, bonuses.energyCostMultiplier)
                    UpgradeBuildingDialog(
                        building = building,
                        energyMult = bonuses.energyCostMultiplier,
                        status = status,
                        feedbackText = upgradeDialogFeedback,
                        onUpgrade = {
                            if (engine.tryUpgradeBuilding(room.id, active.pos)) {
                                hudTick++
                                val after = UpgradeAdvisor.checkBuilding(room, building, owner.coins, owner.energy, bonuses.energyCostMultiplier)
                                if (!after.canUpgrade) {
                                    inspector = null
                                    selectedTile = null
                                    upgradeDialogFeedback = null
                                } else {
                                    upgradeDialogFeedback = "✓ 已升至 ${building.type.displayName} Lv.${building.level} · 可继续升级"
                                }
                            }
                        },
                        onSell = {
                            if (engine.trySellBuilding(room.id, active.pos)) {
                                inspector = null
                                selectedTile = null
                                upgradeDialogFeedback = null
                                hudTick++
                            }
                        },
                        onDismiss = {
                            inspector = null
                            selectedTile = null
                            upgradeDialogFeedback = null
                        }
                    )
                }
            }

            null -> Unit
        }

        // 5. 操作与图标说明弹窗（点击 HUD "?" 打开，自动暂停）
        if (showHelpDialog) {
            ControlsHelpDialog(
                ghostMode = state.isGhostPlayerMode,
                onDismiss = {
                    showHelpDialog = false
                    state.isPaused = pausedBeforeHelp
                    hudTick++
                }
            )
        }

        // 6. 暂停弹窗
        if (showPauseDialog && (state.phase == GamePhase.COUNTDOWN || state.phase == GamePhase.PLAYING)) {
            PauseModalDialog(
                state = state,
                metaStore = metaStore,
                soundSink = soundSink,
                onAudioChanged = {
                    isMuted = metaStore.isMuted || (!metaStore.isBgmEnabled && !metaStore.isSfxEnabled)
                    hudTick++
                },
                onResume = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    state.isPaused = false
                    showPauseDialog = false
                },
                onRestart = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    showPauseDialog = false
                    onPlayAgain()
                },
                onQuit = {
                    soundSink.play(SoundEffect.UI_CLICK)
                    showPauseDialog = false
                    onBackToLobby()
                }
            )
        }

        // 6. 胜负结算弹窗
        if (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT) {
            MatchResultModalDialog(
                state = state,
                onPlayAgain = onPlayAgain,
                onBackToLobby = onBackToLobby
            )
        }
    }
}

@Composable
private fun DockIconTile(
    @DrawableRes iconRes: Int,
    contentDesc: String,
    badge: String?,
    bgColor: Color,
    borderColor: Color,
    badgeColor: Color = DormTokens.TextPrimary,
    enabled: Boolean = true,
    width: Dp = 56.dp,
    height: Dp = 60.dp,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(width)
            .height(height)
            .clickable(enabled = enabled, onClick = onClick),
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.3.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = contentDesc,
                alpha = if (enabled) 1f else 0.45f,
                modifier = Modifier.size(32.dp)
            )
            if (badge != null) {
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
        }
    }
}

@Composable
private fun LiveGameHudBar(
    tick: Int,
    state: GameState,
    watchedSurvivorId: Int?,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    if (state.isGhostPlayerMode) {
        GhostHudBar(tick, state, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
        return
    }
    val player = state.player()
    val displaySurvivor = player
        ?: state.survivors.firstOrNull { it.id == watchedSurvivorId }
        ?: state.survivors.firstOrNull { it.isAlive }
        ?: state.survivors.first()
    val timerText = if (state.phase == GamePhase.COUNTDOWN) {
        "${state.countdownRemaining.toInt()}s"
    } else {
        val remain = (state.survivalLimitSeconds - state.elapsedSeconds).coerceAtLeast(0f).toInt()
        "%02d:%02d".format(remain / 60, remain % 60)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.icon_hud_coin),
                        contentDescription = "金币",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${displaySurvivor.coins.toInt()}", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" +${displaySurvivor.coinRate.toInt()}", color = DormTokens.GoldYellow.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.icon_hud_energy),
                        contentDescription = "电力",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("${displaySurvivor.energy.toInt()}", color = DormTokens.EnergyCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" +${displaySurvivor.energyRate.toInt()}", color = DormTokens.EnergyCyan.copy(alpha = 0.72f), fontSize = 10.sp)
                }
                Text(
                    text = if (state.isSpectatorMode) "👁 ${displaySurvivor.name.take(4)} · ${state.aliveSurvivorsCount()}/${state.survivors.size}" else "👤 ${state.aliveSurvivorsCount()}/${state.survivors.size}",
                    color = if (state.isSpectatorMode) DormTokens.EnergyCyan else DormTokens.SafeGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(7.dp)) {
                    Text(
                        text = "⏱ $timerText",
                        color = if (state.phase == GamePhase.COUNTDOWN) DormTokens.WarningAmber else DormTokens.TextPrimary,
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
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Image(
                        painter = painterResource(R.drawable.icon_action_ghost),
                        contentDescription = "猛鬼",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.phase == GamePhase.COUNTDOWN) "待入场" else "Lv.${state.ghost.level}",
                        color = DormTokens.DangerCrimson,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (state.phase == GamePhase.PLAYING) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "♥ ${state.ghost.hp.toInt()}/${state.ghost.maxHp.toInt()}",
                            color = Color(0xFFFF9AAD),
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HudControls(state.speedMultiplier, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
            }
        }
    }
}

private fun ghostHuntHint(state: GameState): String? {
    val ghost = state.ghost
    val room = state.roomById(ghost.targetRoomId)
    return when {
        state.phase == GamePhase.COUNTDOWN -> "猛鬼尚未苏醒 · 拖动地图侦察宿舍"
        ghost.stunTimer > 0f -> "被控中 · 眩晕 ${ceil(ghost.stunTimer).toInt()}s"
        ghost.rootTimer > 0f -> "被控中 · 定身 ${ceil(ghost.rootTimer).toInt()}s"
        ghost.state == GhostState.RETREATING -> "正在返回祭坛 · 可随时切换目标"
        ghost.state == GhostState.HEALING -> "正在祭坛回血 · 点门或推摇杆出击"
        room == null -> null
        ghost.state == GhostState.ATTACKING_DOOR -> "🎯 正在破门 ${room.label} · 点击其他宿舍可切换目标"
        ghost.state == GhostState.ENTERING_ROOM -> "🎯 正在闯入 ${room.label}"
        else -> "🎯 正在前往 ${room.label} · 点击其他宿舍可切换目标"
    }
}

@Composable
private fun GhostHudBar(
    tick: Int,
    state: GameState,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    val ghost = state.ghost
    val waiting = state.phase == GamePhase.COUNTDOWN
    val remaining = ceil((state.survivalLimitSeconds - state.elapsedSeconds).coerceAtLeast(0f)).toInt()
    val timerText = if (waiting) "苏醒 ${ceil(state.countdownRemaining).toInt()}s"
    else "天亮 %02d:%02d".format(remaining / 60, remaining % 60)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = DormTokens.CardSurface.copy(alpha = 0.95f),
        shape = RoundedCornerShape(DormTokens.RadiusLg),
        border = BorderStroke(1.dp, DormTokens.DangerCrimson.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.icon_action_ghost),
                    contentDescription = null,
                    modifier = Modifier.size(21.dp)
                )
                Surface(
                    color = DormTokens.GhostSurface,
                    shape = RoundedCornerShape(DormTokens.RadiusSm),
                    border = BorderStroke(1.dp, DormTokens.DangerCrimson)
                ) {
                    Text(
                        text = "Lv.${ghost.level} 猎梦",
                        color = DormTokens.GhostAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GhostHudMeter(ghost.hpRatio, DormTokens.DangerCrimson, DormTokens.GhostAccent)
                    GhostHudMeter(ghost.xpRatio, DormTokens.GhostPurple, DormTokens.EnergyCyan)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "♥ ${ghost.hp.toInt()}/${ghost.maxHp.toInt()}",
                        color = Color(0xFFFFCED9),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false
                    )
                    Text(
                        "XP ${(ghost.xpRatio * 100).toInt()}%",
                        color = Color(0xFFC6A1FF),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🎯 猎物 ${state.aliveSurvivorsCount()}/${state.survivors.size}",
                    color = DormTokens.GhostAccent,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(DormTokens.RadiusSm)) {
                    Text(
                        text = "⏱ $timerText",
                        color = if (waiting) DormTokens.WarningAmber else DormTokens.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                    )
                }
                HudControls(state.speedMultiplier, isMuted, onToggleSpeed, onToggleMute, onShowHelp, onPause)
            }
        }
    }
}

@Composable
private fun GhostHudMeter(ratio: Float, startColor: Color, endColor: Color) {
    Canvas(modifier = Modifier.fillMaxWidth().height(7.dp)) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(DormTokens.NightBg, cornerRadius = radius)
        val filled = size.width * ratio
        if (filled > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(startColor, endColor), endX = size.width),
                size = Size(filled, size.height),
                cornerRadius = radius
            )
        }
        drawRoundRect(DormTokens.BorderSubtle, cornerRadius = radius, style = Stroke(width = 1.dp.toPx()))
    }
}

@Composable
private fun GhostActionDock(
    tick: Int,
    state: GameState,
    isFollowing: Boolean,
    onSkill: (GhostSkillType) -> Unit,
    onRetreat: () -> Unit,
    onFollow: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    val g = state.ghost
    val canAct = state.phase == GamePhase.PLAYING && !state.isPaused &&
        g.state != GhostState.WAITING && g.state != GhostState.DEAD
    val stunned = g.state == GhostState.STUNNED || g.stunTimer > 0f

    fun skillStatus(level: Int, cooldown: Float, active: Boolean = false): String = when {
        g.level < level -> "Lv.${level}解锁"
        !canAct -> "待入场"
        stunned -> "被控中"
        active -> "释放中"
        cooldown > 0f -> "${ceil(cooldown).toInt()}s"
        else -> "就绪"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostActionTile(
                label = "狂暴",
                icon = "🔥",
                status = skillStatus(GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL, g.rageCooldown, g.isRaging),
                accent = DormTokens.DangerCrimson,
                enabled = canAct && !stunned && g.level >= GameBalanceConfig.GHOST_RAGE_UNLOCK_LEVEL && g.rageCooldown <= 0f,
                highlighted = g.isRaging,
                onClick = { onSkill(GhostSkillType.RAGE) }
            )
            GhostActionTile(
                label = "震撼",
                icon = "⚡",
                status = skillStatus(GameBalanceConfig.GHOST_SHOCK_UNLOCK_LEVEL, g.shockCooldown),
                accent = DormTokens.GhostPurple,
                enabled = canAct && !stunned && g.level >= GameBalanceConfig.GHOST_SHOCK_UNLOCK_LEVEL && g.shockCooldown <= 0f,
                onClick = { onSkill(GhostSkillType.SHOCK) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostActionTile(
                label = "回祭坛",
                icon = "🩸",
                status = when {
                    !canAct -> "待入场"
                    stunned -> "被控中"
                    g.rootTimer > 0f -> "定身中"
                    g.state == GhostState.HEALING -> "回血中"
                    g.state == GhostState.RETREATING -> "撤退中"
                    else -> "撤退回血"
                },
                accent = DormTokens.SafeGreen,
                enabled = canAct && !stunned,
                onClick = onRetreat
            )
            GhostActionTile(
                label = "锁定鬼",
                icon = "",
                iconRes = R.drawable.icon_action_ghost,
                status = if (isFollowing) "跟随中" else "自由视角",
                accent = DormTokens.DangerCrimson,
                statusColor = if (isFollowing) DormTokens.GoldYellow else DormTokens.TextSecondary,
                enabled = state.phase == GamePhase.COUNTDOWN || canAct,
                highlighted = isFollowing,
                onClick = onFollow
            )
        }
    }
}

@Composable
private fun GhostActionTile(
    label: String,
    icon: String,
    status: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    @DrawableRes iconRes: Int? = null,
    highlighted: Boolean = false,
    statusColor: Color = accent
) {
    Surface(
        modifier = Modifier
            .width(62.dp)
            .heightIn(min = 62.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(DormTokens.RadiusMd),
        color = if (enabled || highlighted) DormTokens.NightBg.copy(alpha = 0.95f) else DormTokens.CardElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.4.dp, if (enabled || highlighted) accent else DormTokens.BorderAccent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .background(accent.copy(alpha = if (highlighted) 0.25f else if (enabled) 0.15f else 0f))
                .padding(horizontal = 2.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
        ) {
            if (iconRes == null) {
                Text(icon, fontSize = 20.sp, lineHeight = 21.sp, color = accent.copy(alpha = if (enabled) 1f else 0.55f))
            } else {
                Image(painterResource(iconRes), contentDescription = null, modifier = Modifier.size(21.dp))
            }
            Text(label, color = DormTokens.TextPrimary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                status,
                color = if (enabled || highlighted) statusColor else DormTokens.TextSecondary,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
                softWrap = false
            )
        }
    }
}

private fun Modifier.hudAction(label: String, onClick: () -> Unit): Modifier =
    semantics { contentDescription = label }.clickable(role = Role.Button, onClick = onClick)

@Composable
private fun HudControls(
    speed: Int,
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.hudAction("切换倍速", onToggleSpeed),
            color = DormTokens.GhostPurple.copy(alpha = 0.28f),
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
        ) {
            Text(
                text = "${speed}x",
                color = Color(0xFFE5D1FF),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction(if (isMuted) "取消静音" else "静音", onToggleMute),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = if (isMuted) "🔇" else "🔊",
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction("帮助", onShowHelp),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = "?",
                color = DormTokens.EnergyCyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.hudAction("暂停", onPause),
            color = DormTokens.CardElevated,
            shape = RoundedCornerShape(7.dp)
        ) {
            Text(
                text = "⏸",
                color = DormTokens.TextPrimary,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun InteractiveMiniMap(
    tick: Int,
    state: GameState,
    camera: CameraController,
    onJump: (Float, Float) -> Unit
) {
    Surface(
        color = Color(0xDC0F0C1A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent),
        modifier = Modifier
            .size(width = 88.dp, height = 86.dp)
            .pointerInput(state) {
                detectTapGestures { pos ->
                    onJump(pos.x / size.width, pos.y / size.height)
                }
            }
            .pointerInput(state) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onJump(change.position.x / size.width, change.position.y / size.height)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            @Suppress("UNUSED_VARIABLE")
            val frameSync = tick
            val sx = size.width / state.mapWidth.toFloat()
            val sy = size.height / state.mapHeight.toFloat()
            val player = state.player()
            val playerRoomId = player?.roomId

            // 1. 实时绘制 16 间真实异形房间轮廓
            for (room in state.rooms) {
                val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                val color = when {
                    owner != null && !owner.isAlive -> Color(0xFF5A1D2B)
                    state.isGhostPlayerMode && room.id == state.ghost.targetRoomId -> DormTokens.DangerCrimson
                    room.id == playerRoomId -> DormTokens.SafeGreen
                    owner != null -> DormTokens.EnergyCyan.copy(alpha = 0.72f)
                    else -> DormTokens.TextMuted.copy(alpha = 0.42f)
                }
                for (tilePos in room.floorTiles) {
                    drawRect(
                        color = color,
                        topLeft = Offset(tilePos.x * sx, tilePos.y * sy),
                        size = Size(sx + 0.6f, sy + 0.6f)
                    )
                }
            }

            // 1.5 找房阶段在小地图标注玩家当前位置（绿点白边）
            if (player != null && player.isAlive && !player.isSleeping) {
                val pCenter = Offset(player.x * sx, player.y * sy)
                drawCircle(Color.White, radius = 5.5f, center = pCenter)
                drawCircle(DormTokens.SafeGreen, radius = 3.8f, center = pCenter)
            }

            // 2. 猛鬼红点（加白边提升小地图辨识度）
            if (state.phase == GamePhase.PLAYING) {
                val gCenter = Offset(state.ghost.x * sx, state.ghost.y * sy)
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 6.5f, center = gCenter)
                drawCircle(DormTokens.DangerCrimson, radius = 4.8f, center = gCenter)
            }

            // 3. 白色当前视野框
            val bounds = camera.visibleTileBounds()
            drawRect(
                color = Color.White.copy(alpha = 0.9f),
                topLeft = Offset(bounds[0] * sx, bounds[1] * sy),
                size = Size(bounds[2] * sx, bounds[3] * sy),
                style = Stroke(width = 2f)
            )
        }
    }
}

@Composable
private fun VirtualJoystick(
    modifier: Modifier = Modifier,
    ghostMode: Boolean = false,
    onMove: (Float, Float) -> Unit
) {
    val move by rememberUpdatedState(onMove)
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    val arrowPaths = remember { Array(4) { Path() } }
    var cachedRadius by remember { mutableFloatStateOf(-1f) }
    Box(
        modifier = modifier
            .size(if (ghostMode) 112.dp else 124.dp)
            .semantics { contentDescription = "方向摇杆" }
            .pointerInput(Unit) {
                val centerPx = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.width / 2f * 0.68f
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                active.consume()
                                val raw = active.position - centerPx
                                val len = hypot(raw.x, raw.y)
                                knobOffset = if (len > maxR) Offset(raw.x / len * maxR, raw.y / len * maxR) else raw
                                move(knobOffset.x / maxR, knobOffset.y / maxR)
                            } else if (knobOffset != Offset.Zero) {
                                knobOffset = Offset.Zero
                                move(0f, 0f)
                            }
                        }
                    }
                } finally {
                    knobOffset = Offset.Zero
                    move(0f, 0f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(color = Color(0x88161326), radius = r, center = center)
            if (ghostMode) {
                drawCircle(
                    color = DormTokens.DangerCrimson.copy(alpha = 0.65f),
                    radius = r - 1.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                drawCircle(DormTokens.BorderAccent, r, center, style = Stroke(width = 3f))
            }

            if (cachedRadius != r) {
                cachedRadius = r
                val d = r * 0.70f
                val a = 7f
                arrowPaths[0].apply {
                    reset(); moveTo(center.x, center.y - d - a); lineTo(center.x - a, center.y - d + a * 0.6f); lineTo(center.x + a, center.y - d + a * 0.6f); close()
                }
                arrowPaths[1].apply {
                    reset(); moveTo(center.x, center.y + d + a); lineTo(center.x - a, center.y + d - a * 0.6f); lineTo(center.x + a, center.y + d - a * 0.6f); close()
                }
                arrowPaths[2].apply {
                    reset(); moveTo(center.x - d - a, center.y); lineTo(center.x - d + a * 0.6f, center.y - a); lineTo(center.x - d + a * 0.6f, center.y + a); close()
                }
                arrowPaths[3].apply {
                    reset(); moveTo(center.x + d + a, center.y); lineTo(center.x + d - a * 0.6f, center.y - a); lineTo(center.x + d - a * 0.6f, center.y + a); close()
                }
            }
            val arrowColor = DormTokens.TextSecondary.copy(alpha = 0.72f)
            val knobCenter = center + knobOffset
            if (ghostMode) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(DormTokens.DangerCrimson.copy(alpha = 0.56f), Color.Transparent), knobCenter, r * 0.56f),
                    radius = r * 0.56f,
                    center = knobCenter
                )
                drawCircle(
                    brush = Brush.linearGradient(listOf(DormTokens.GhostGradientTop, DormTokens.GhostGradientBottom)),
                    radius = r * 0.39f,
                    center = knobCenter
                )
                drawCircle(
                    color = Color(0xFFFFCED9),
                    radius = r * 0.39f,
                    center = knobCenter,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                for (path in arrowPaths) drawPath(path, arrowColor)
                drawCircle(DormTokens.SafeGreen.copy(alpha = 0.92f), r * 0.34f, knobCenter)
            }
        }
    }
}

private fun previewRangeTilesFor(type: BuildingType, level: Int, room: RoomState?): Float {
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
private fun BuildFacilitySheet(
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
private fun BuildingIconBox(type: BuildingType, size: Dp = 36.dp) {
    @DrawableRes val res: Int = when (type) {
        BuildingType.TURRET -> R.drawable.sprite_turret
        BuildingType.GAME_CONSOLE -> R.drawable.sprite_console
        BuildingType.REPAIR_STATION -> R.drawable.sprite_repair
        BuildingType.COPPER_MINE -> R.drawable.sprite_mine
        BuildingType.ENERGY_SHIELD -> R.drawable.sprite_shield_tech
        BuildingType.FRIDGE -> R.drawable.sprite_tech_fridge
        BuildingType.TALISMAN_LAUNCHER -> R.drawable.sprite_talisman_tech
        BuildingType.ATM -> R.drawable.sprite_tech_atm
        BuildingType.TRAP_NET -> R.drawable.sprite_tech_trap_net
        BuildingType.THORNS -> R.drawable.sprite_tech_thorns
        BuildingType.GUILLOTINE -> R.drawable.sprite_tech_guillotine
        BuildingType.WATCH_TOWER -> R.drawable.sprite_tech_watch_tower
        BuildingType.PARTICLE_ACCELERATOR -> R.drawable.sprite_tech_accelerator
        BuildingType.HOLY_WATER -> R.drawable.sprite_tech_holy_water
        BuildingType.FROST_TURRET -> R.drawable.sprite_tech_frost_turret
        BuildingType.TESLA_COIL -> R.drawable.sprite_tech_tesla_coil
        BuildingType.GOLD_MAGNET -> R.drawable.sprite_tech_gold_magnet
        BuildingType.EMP_JAMMER -> R.drawable.sprite_tech_emp_jammer
        BuildingType.BARBED_MINE -> R.drawable.sprite_tech_barbed_mine
        else -> 0
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(DormTokens.NightBg),
        contentAlignment = Alignment.Center
    ) {
        if (res != 0) {
            Image(painter = painterResource(res), contentDescription = type.displayName, modifier = Modifier.size(size * 0.84f))
        } else {
            Text(
                text = type.iconSymbol,
                color = DormTokens.EnergyCyan,
                fontSize = (size.value * 0.52f).sp
            )
        }
    }
}

@Composable
private fun ControlsHelpDialog(ghostMode: Boolean, onDismiss: () -> Unit) {
    val accent = if (ghostMode) DormTokens.DangerCrimson else DormTokens.EnergyCyan
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (ghostMode) "猎梦模式 · 操作说明" else "操作与图标说明",
                    color = DormTokens.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                val tips = if (ghostMode) listOf(
                    "🎯 点门狩猎" to "点有猎物的宿舍或房门，自动寻路、破门并淘汰舍友。",
                    "🕹 摇杆走位" to "摇杆、WASD 或方向键可接管移动，贴近房门松手即可攻门。",
                    "🔥 主动技能" to "Lv.3 狂暴，Lv.5 震撼。符咒可打断技能并眩晕 3 秒。",
                    "🩸 回祭坛" to "撤离战斗并回血，途中可点门或推摇杆再次出击。诱捕器可拦截撤退。",
                    "🗺 锁定鬼" to "跟随猛鬼。拖图或点小地图切换为自由视角。"
                ) else listOf(
                    "🕹 方向移动" to "倒计时阶段控制角色寻找空宿舍",
                    "🖐 拖动缩放" to "单指拖屏移动，＋/－或双指缩放",
                    "🗺 小地图" to "点击/拖动小地图瞬移视角",
                    "🛏 上床防御" to "进空房点亮上床，再点地板建造",
                    "🔧 功能按钮" to "应急修门 / 回到自己房间 / 追踪猛鬼",
                    "👆 建造技巧" to "点图标预览说明与射程，再点直接建"
                )
                tips.forEach { (icon, desc) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = DormTokens.CardElevated, shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = icon,
                                color = DormTokens.GoldYellow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(desc, color = DormTokens.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = DormTokens.NightBg)
                ) {
                    Text("知道了", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun UpgradeFeedbackBanner(text: String) {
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
private fun UpgradeBlockedHintPill(status: UpgradeStatus) {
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
private fun UpgradeBedDialog(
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
private fun UpgradeDoorDialog(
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

private fun buildingStatsSummary(type: BuildingType, level: Int): String {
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
private fun UpgradeBuildingDialog(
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
private fun PauseModalDialog(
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
private fun MatchResultModalDialog(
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
private fun ResultStatTile(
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
