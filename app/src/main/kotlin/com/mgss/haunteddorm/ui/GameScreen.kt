package com.mgss.haunteddorm.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.SoundSink
import com.mgss.haunteddorm.game.model.BuildingCategory
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.game.strategy.StrategyRegistry
import com.mgss.haunteddorm.ui.design.DormTokens
import kotlin.math.abs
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
    val camera = remember(matchKey) { CameraController(state.mapWidth, state.mapHeight) }

    var renderTick by remember(matchKey) { mutableIntStateOf(0) }
    var animTime by remember(matchKey) { mutableFloatStateOf(0f) }
    var selectedTile by remember(matchKey) { mutableStateOf<GridPos?>(null) }
    var inspector by remember(matchKey) { mutableStateOf<ActiveInspector?>(null) }
    var showPauseDialog by remember(matchKey) { mutableStateOf(false) }
    var showHelpDialog by remember(matchKey) { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(soundSink.isMuted) }
    var rewardRecorded by remember(matchKey) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val pressedKeys = remember(matchKey) { mutableSetOf<Key>() }

    LaunchedEffect(matchKey) {
        focusRequester.requestFocus()
    }

    // 切后台自动暂停，防止状态推进失真
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, matchKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE &&
                (state.phase == GamePhase.COUNTDOWN || state.phase == GamePhase.PLAYING)
            ) {
                state.isPaused = true
                showPauseDialog = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 60fps 主游戏循环
    LaunchedEffect(matchKey) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    engine.step(dt)
                    animTime += dt
                    if (camera.isFollowingGhost && state.phase == GamePhase.PLAYING) {
                        camera.smoothFollowWorld(state.ghost.x, state.ghost.y, dt, responsiveness = 9.0f)
                    } else if (camera.isFollowingPlayer) {
                        val player = state.player()
                        if (player != null && !player.isSleeping && player.isAlive) {
                            camera.smoothFollowWorld(player.x, player.y, dt, responsiveness = 10.5f)
                        }
                    }
                    if (!rewardRecorded && (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT)) {
                        rewardRecorded = true
                        metaStore.recordMatchResult(
                            won = state.phase == GamePhase.VICTORY,
                            rewardCoins = state.rewardCoinsGranted
                        )
                    }
                    renderTick++
                }
                lastNs = frameNs
            }
        }
    }

    // 显式读取 renderTick 保证 60fps UI/Canvas 同步刷新
    @Suppress("UNUSED_VARIABLE")
    val frame = renderTick

    val player = state.player()
    val playerRoom = state.roomById(player?.roomId)
    val emptyRoomUnderPlayer = if (player != null && !player.isSleeping) engine.getPlayerCurrentEmptyRoom() else null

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
                    if (dx != 0f || dy != 0f) {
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
                            camera.centerOnWorld(r.bedPos.x + 0.5f, r.bedPos.y + 0.5f)
                        }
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
                        val tilePos = camera.screenToTile(tap.x, tap.y) ?: return@detectTapGestures
                        selectedTile = tilePos

                        // 方案A：找房阶段仅使用方向移动，不再点击空地乱跑
                        val p = state.player()
                        if (p == null || !p.isAlive || !p.isSleeping) {
                            inspector = null
                            return@detectTapGestures
                        }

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
                                    inspector = ActiveInspector.UpgradeDoor(ownedRoom.id)
                                }
                                isBedHit -> {
                                    inspector = ActiveInspector.UpgradeBed(ownedRoom.id)
                                }
                                isDoorTile -> {
                                    inspector = ActiveInspector.UpgradeDoor(ownedRoom.id)
                                }
                                tilePos in ownedRoom.floorTiles -> {
                                    val existing = ownedRoom.buildingAt(tilePos)
                                    inspector = if (existing != null) {
                                        ActiveInspector.UpgradeBuilding(ownedRoom.id, tilePos)
                                    } else {
                                        ActiveInspector.BuildTile(ownedRoom.id, tilePos)
                                    }
                                }
                                else -> inspector = null
                            }
                        }
                    }
                }
        ) {
            renderDormWorld(
                state = state,
                camera = camera,
                atlas = atlas,
                selectedTile = selectedTile,
                animTimeSec = animTime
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
                tick = renderTick,
                state = state,
                isMuted = isMuted,
                onToggleSpeed = {
                    state.speedMultiplier = when (state.speedMultiplier) {
                        1 -> 2
                        2 -> 3
                        else -> 1
                    }
                },
                onToggleMute = {
                    isMuted = !isMuted
                    soundSink.isMuted = isMuted
                    metaStore.isMuted = isMuted
                },
                onShowHelp = { showHelpDialog = true },
                onPause = {
                    state.isPaused = true
                    showPauseDialog = true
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
                    if (latestAlert != null) {
                        Surface(
                            color = (if (latestAlert.isDanger) DormTokens.DangerCrimson else DormTokens.CardSurface).copy(alpha = 0.84f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (latestAlert.isDanger) Color(0xFFFF8FA3) else DormTokens.BorderAccent.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = latestAlert.message,
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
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
            if (player != null && player.isAlive && !player.isSleeping && !config.isSpectatorMode) {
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

                if (player != null && player.isAlive && !player.isSleeping && !config.isSpectatorMode) {
                    val canSleep = emptyRoomUnderPlayer != null
                    DockIconTile(
                        iconRes = R.drawable.icon_action_sleep,
                        contentDesc = "上床睡觉",
                        badge = emptyRoomUnderPlayer?.label ?: "进房",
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
                                    camera.centerOnWorld(r.bedPos.x + 0.5f, r.bedPos.y + 0.5f)
                                }
                            }
                        }
                    )
                } else {
                    if (player != null && playerRoom != null && player.isAlive && !config.isSpectatorMode) {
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
                            onClick = { engine.tryUseEmergencyRepair(playerRoom.id) }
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
                                camera.centerOnWorld(playerRoom.bedPos.x + 0.5f, playerRoom.bedPos.y + 0.5f)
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
                        pos = active.pos,
                        coins = owner.coins.toInt(),
                        energy = owner.energy.toInt(),
                        energyCostMult = bonuses.energyCostMultiplier,
                        onBuild = { type ->
                            if (engine.tryBuild(room.id, type, active.pos)) {
                                inspector = null
                            }
                        },
                        onDismiss = { inspector = null }
                    )
                }
            }

            is ActiveInspector.UpgradeBed -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room != null && owner != null && owner.isAlive) {
                    UpgradeBedDialog(
                        room = room,
                        coins = owner.coins.toInt(),
                        energy = owner.energy.toInt(),
                        energyMult = bonuses.energyCostMultiplier,
                        onUpgrade = {
                            if (engine.tryUpgradeBed(room.id)) inspector = null
                        },
                        onDismiss = { inspector = null }
                    )
                }
            }

            is ActiveInspector.UpgradeDoor -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                if (room != null && owner != null && owner.isAlive) {
                    UpgradeDoorDialog(
                        room = room,
                        coins = owner.coins.toInt(),
                        energy = owner.energy.toInt(),
                        energyMult = bonuses.energyCostMultiplier,
                        doorMult = bonuses.doorHpMultiplier,
                        onUpgrade = {
                            if (engine.tryUpgradeDoor(room.id)) inspector = null
                        },
                        onDismiss = { inspector = null }
                    )
                }
            }

            is ActiveInspector.UpgradeBuilding -> {
                val room = state.roomById(active.roomId)
                val owner = room?.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                val building = room?.buildingAt(active.pos)
                if (room != null && owner != null && owner.isAlive && building != null) {
                    UpgradeBuildingDialog(
                        room = room,
                        building = building,
                        coins = owner.coins.toInt(),
                        energy = owner.energy.toInt(),
                        energyMult = bonuses.energyCostMultiplier,
                        onUpgrade = {
                            if (engine.tryUpgradeBuilding(room.id, active.pos)) inspector = null
                        },
                        onSell = {
                            if (engine.trySellBuilding(room.id, active.pos)) inspector = null
                        },
                        onDismiss = { inspector = null }
                    )
                }
            }

            null -> Unit
        }

        // 5. 操作与图标说明弹窗（点击 HUD "?" 打开）
        if (showHelpDialog) {
            ControlsHelpDialog(onDismiss = { showHelpDialog = false })
        }

        // 6. 暂停弹窗
        if (showPauseDialog && (state.phase == GamePhase.COUNTDOWN || state.phase == GamePhase.PLAYING)) {
            PauseModalDialog(
                state = state,
                onResume = {
                    state.isPaused = false
                    showPauseDialog = false
                },
                onRestart = {
                    showPauseDialog = false
                    onPlayAgain()
                },
                onQuit = {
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
    isMuted: Boolean,
    onToggleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onShowHelp: () -> Unit,
    onPause: () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    val player = state.player()
    val displaySurvivor = player ?: state.survivors.firstOrNull { it.isAlive } ?: state.survivors.first()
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
                Text("👤 ${state.aliveSurvivorsCount()}/${state.survivors.size}", color = DormTokens.SafeGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.clickable(onClick = onToggleSpeed),
                        color = DormTokens.GhostPurple.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, DormTokens.GhostPurple.copy(alpha = 0.65f))
                    ) {
                        Text(
                            text = "${state.speedMultiplier}x",
                            color = Color(0xFFE5D1FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier.clickable(onClick = onToggleMute),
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
                        modifier = Modifier.clickable(onClick = onShowHelp),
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
                        modifier = Modifier.clickable(onClick = onPause),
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
    @Suppress("UNUSED_VARIABLE")
    val frameSync = tick
    Surface(
        color = Color(0xDC0F0C1A),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, DormTokens.BorderAccent),
        modifier = Modifier
            .size(width = 88.dp, height = 108.dp)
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
            val sx = size.width / state.mapWidth.toFloat()
            val sy = size.height / state.mapHeight.toFloat()
            val playerRoomId = state.player()?.roomId

            // 1. 实时绘制 16 间真实异形房间轮廓
            for (room in state.rooms) {
                val owner = room.ownerSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
                val color = when {
                    owner != null && !owner.isAlive -> Color(0xFF5A1D2B)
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

            // 2. 猛鬼红点
            if (state.phase == GamePhase.PLAYING) {
                drawCircle(
                    color = DormTokens.DangerCrimson,
                    radius = 4.5f,
                    center = Offset(state.ghost.x * sx, state.ghost.y * sy)
                )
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
    onMove: (Float, Float) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .size(124.dp)
            .pointerInput(Unit) {
                val centerPx = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.width / 2f * 0.68f
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val active = event.changes.firstOrNull { it.pressed }
                        if (active != null) {
                            active.consume()
                            val raw = active.position - centerPx
                            val len = hypot(raw.x, raw.y)
                            knobOffset = if (len > maxR) Offset(raw.x / len * maxR, raw.y / len * maxR) else raw
                            onMove(knobOffset.x / maxR, knobOffset.y / maxR)
                        } else if (knobOffset != Offset.Zero) {
                            knobOffset = Offset.Zero
                            onMove(0f, 0f)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(color = Color(0x88161326), radius = r, center = center)
            drawCircle(color = DormTokens.BorderAccent, radius = r, center = center, style = Stroke(width = 3f))

            // 十字方向指示箭头（提示使用方向控制移动）
            val d = r * 0.70f
            val a = 7f
            val arrowColor = DormTokens.TextSecondary.copy(alpha = 0.72f)
            drawPath(Path().apply {
                moveTo(center.x, center.y - d - a)
                lineTo(center.x - a, center.y - d + a * 0.6f)
                lineTo(center.x + a, center.y - d + a * 0.6f)
                close()
            }, arrowColor)
            drawPath(Path().apply {
                moveTo(center.x, center.y + d + a)
                lineTo(center.x - a, center.y + d - a * 0.6f)
                lineTo(center.x + a, center.y + d - a * 0.6f)
                close()
            }, arrowColor)
            drawPath(Path().apply {
                moveTo(center.x - d - a, center.y)
                lineTo(center.x - d + a * 0.6f, center.y - a)
                lineTo(center.x - d + a * 0.6f, center.y + a)
                close()
            }, arrowColor)
            drawPath(Path().apply {
                moveTo(center.x + d + a, center.y)
                lineTo(center.x + d - a * 0.6f, center.y - a)
                lineTo(center.x + d - a * 0.6f, center.y + a)
                close()
            }, arrowColor)

            drawCircle(
                color = DormTokens.SafeGreen.copy(alpha = 0.92f),
                radius = r * 0.34f,
                center = center + knobOffset
            )
        }
    }
}

@Composable
private fun BuildFacilitySheet(
    room: RoomState,
    pos: GridPos,
    coins: Int,
    energy: Int,
    energyCostMult: Float,
    onBuild: (BuildingType) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val items = if (selectedTab == 0) BuildingType.BUILDABLE_BASIC else BuildingType.BUILDABLE_TECH
    var inspectedType by remember(selectedTab) { mutableStateOf(items.first()) }

    val (selCoin, selEnergy) = GameBalanceConfig.buildCost(inspectedType, 1, energyCostMult)
    val selAtLimit = room.countType(inspectedType) >= inspectedType.maxPerRoom
    val selAffordable = !selAtLimit && coins >= selCoin && energy >= selEnergy
    val selCostStr = if (selAtLimit) "已达房间上限" else buildingCostLabel(inspectedType, 1, energyCostMult)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x55000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false, onClick = {}),
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            border = BorderStroke(1.dp, DormTokens.BorderAccent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${room.label} (${pos.x},${pos.y}) · ",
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
                        .heightIn(max = 228.dp)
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
    @DrawableRes val res = when (type) {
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
        else -> null
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(DormTokens.NightBg),
        contentAlignment = Alignment.Center
    ) {
        if (res != null) {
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
private fun ControlsHelpDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.EnergyCyan.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("操作与图标说明", color = DormTokens.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                val tips = listOf(
                    "🕹 / WASD" to "方向移动寻找空宿舍（倒计时阶段）",
                    "🖐 / 滚轮" to "单指拖拽移动视野，＋/－、双指或滚轮缩放",
                    "🗺 小地图" to "点击/拖动小地图瞬移视角，白框为当前视野",
                    "🛏 上床" to "走进空房后点亮，上床关门后点房间格子建造",
                    "🔧 / 🏠 / 👹" to "应急修门 / 回到自己房间 / 切换追踪猛鬼",
                    "👆 建造提示" to "面板中点图标查看道具说明，再点一次直接建造"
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
                    colors = ButtonDefaults.buttonColors(containerColor = DormTokens.EnergyCyan, contentColor = Color(0xFF041C28))
                ) {
                    Text("知道了", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun UpgradeBedDialog(
    room: RoomState,
    coins: Int,
    energy: Int,
    energyMult: Float,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit
) {
    val cur = GameBalanceConfig.bedDef(room.bedLevel)
    val next = if (room.bedLevel < 12) GameBalanceConfig.bedDef(room.bedLevel + 1) else null
    val nextEnergy = next?.let { if (it.energyCost == 0) 0 else kotlin.math.max(1, (it.energyCost * energyMult).toInt()) } ?: 0
    val doorOk = next == null || room.door.level >= next.requiredDoorLevel
    val canAfford = next != null && doorOk && coins >= next.coinCost && energy >= nextEnergy

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("${cur.name} (Lv.${room.bedLevel})", color = DormTokens.GoldYellow, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(6.dp))
                Text("当前产出：${cur.coinPerSec} 金币/秒", color = DormTokens.TextPrimary, fontSize = 13.sp)
                if (next != null) {
                    Text("下一级（${next.name}）：${next.coinPerSec} 金币/秒", color = DormTokens.SafeGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    if (!doorOk) {
                        Text("前置需求：需将宿舍门升至 Lv.${next.requiredDoorLevel}", color = DormTokens.DangerCrimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "升级费用：${next.coinCost} 金币" + if (nextEnergy > 0) " + $nextEnergy 电力" else "",
                        color = DormTokens.GoldYellow,
                        fontSize = 13.sp
                    )
                } else {
                    Text("已达最高圣光等级！", color = DormTokens.GoldYellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                            enabled = canAfford,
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
    coins: Int,
    energy: Int,
    energyMult: Float,
    doorMult: Float,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit
) {
    val cur = GameBalanceConfig.doorDef(room.door.level)
    val next = if (room.door.level < 12) GameBalanceConfig.doorDef(room.door.level + 1) else null
    val nextEnergy = next?.let { if (it.energyCost == 0) 0 else kotlin.math.max(1, (it.energyCost * energyMult).toInt()) } ?: 0
    val canAfford = next != null && !room.door.isBroken && coins >= next.coinCost && energy >= nextEnergy

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DormTokens.CardSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, DormTokens.EnergyCyan.copy(alpha = 0.7f))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("${cur.name} (Lv.${room.door.level})", color = DormTokens.EnergyCyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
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
                            enabled = canAfford,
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

@Composable
private fun UpgradeBuildingDialog(
    room: RoomState,
    building: com.mgss.haunteddorm.game.model.BuildingInstance,
    coins: Int,
    energy: Int,
    energyMult: Float,
    onUpgrade: () -> Unit,
    onSell: () -> Unit,
    onDismiss: () -> Unit
) {
    val canLevelUp = building.level < building.type.maxLevel
    val nextLv = building.level + 1
    val (cCost, eCost) = if (canLevelUp) GameBalanceConfig.buildCost(building.type, nextLv, energyMult) else (0 to 0)
    val consoleReq = if (canLevelUp && building.type == BuildingType.TURRET) GameBalanceConfig.turretDef(nextLv).requiredConsoleLevel else 0
    val consoleOk = room.maxConsoleLevel() >= consoleReq
    val canAfford = canLevelUp && consoleOk && coins >= cCost && energy >= eCost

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
                Spacer(modifier = Modifier.height(6.dp))
                Text(building.type.shortDesc, color = DormTokens.TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(8.dp))

                if (canLevelUp) {
                    if (!consoleOk) {
                        Text("前置需求：需房间内有 Lv.$consoleReq 游戏机", color = DormTokens.DangerCrimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("升级至 Lv.$nextLv：${buildingCostLabel(building.type, nextLv, energyMult)}", color = DormTokens.GoldYellow, fontSize = 13.sp)
                } else {
                    Text("该设施已达满级", color = DormTokens.SafeGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                            enabled = canAfford,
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
            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("对局已暂停", color = DormTokens.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(6.dp))
                Text("当前策略：$sStrat vs $gStrat", color = DormTokens.TextSecondary, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(16.dp))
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
    val totalSec = state.elapsedSeconds.toInt()
    val timeFmt = "%02d:%02d".format(totalSec / 60, totalSec % 60)
    val playerDmg = (state.player()?.totalDamageDealt ?: state.survivors.sumOf { it.totalDamageDealt }).toInt()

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
            border = BorderStroke(1.5.dp, if (won) DormTokens.GoldYellow.copy(alpha = 0.75f) else DormTokens.DangerCrimson.copy(alpha = 0.75f))
        ) {
            Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = (if (won) DormTokens.SafeGreen else DormTokens.DangerCrimson).copy(alpha = 0.16f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = if (won) "守夜成功" else "防线沦陷",
                        color = if (won) DormTokens.SafeGreen else DormTokens.DangerCrimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (won) "大 获 全 胜" else "挑 战 失 败",
                    color = if (won) DormTokens.GoldYellow else DormTokens.DangerCrimson,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(state.victoryReason, color = DormTokens.TextSecondary, fontSize = 12.5.sp)

                Spacer(modifier = Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultStatTile("存活时长", timeFmt, DormTokens.TextPrimary, Modifier.weight(1f))
                        ResultStatTile("猛鬼最高", "Lv.${state.ghost.maxLevelReached}", DormTokens.DangerCrimson, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultStatTile("累计输出", "$playerDmg", DormTokens.EnergyCyan, Modifier.weight(1f))
                        ResultStatTile("舍友存活", "${state.aliveSurvivorsCount()} / ${state.survivors.size}", DormTokens.SafeGreen, Modifier.weight(1f))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = DormTokens.GoldYellow.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DormTokens.GoldYellow.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("获得蜜獾币奖励", color = DormTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("+${state.rewardCoinsGranted} 蜜獾币", color = DormTokens.GoldYellow, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onBackToLobby,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(1.dp, DormTokens.BorderAccent)
                    ) {
                        Text("返回大厅", color = DormTokens.TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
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

@Composable
private fun ResultStatTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = DormTokens.CardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DormTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = DormTokens.TextSecondary, fontSize = 11.sp)
            Text(value, color = valueColor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
