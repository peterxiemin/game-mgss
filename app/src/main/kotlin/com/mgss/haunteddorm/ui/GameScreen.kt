package com.mgss.haunteddorm.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.mgss.haunteddorm.game.model.BuildingType
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GhostState
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import com.mgss.haunteddorm.game.model.RoomState
import com.mgss.haunteddorm.ui.design.DormTokens
import com.mgss.haunteddorm.ui.gl3d.Camera3DController
import com.mgss.haunteddorm.ui.gl3d.Dorm3DOverlay
import com.mgss.haunteddorm.ui.gl3d.DormGlRenderer
import com.mgss.haunteddorm.ui.gl3d.DormGlView
import com.mgss.haunteddorm.ui.gl3d.DormSceneMeshBuilder
import com.mgss.haunteddorm.ui.gl3d.RenderSnapshot3D
import com.mgss.haunteddorm.ui.gl3d.SnapshotBuilder3D
import com.mgss.haunteddorm.ui.gl3d.WorldPick3D
import com.mgss.haunteddorm.ui.gl3d.isOpenGlEs30Supported
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal sealed class ActiveInspector {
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
    val context = LocalContext.current
    val gl3dSupported = remember(context) { isOpenGlEs30Supported(context) }
    var is3DMode by remember(matchKey) { mutableStateOf(metaStore.prefer3DMode && gl3dSupported) }
    var gl3dFallbackNotice by remember(matchKey) { mutableStateOf<String?>(null) }
    var glAttempt by remember(matchKey) { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val camera3d = remember(matchKey) {
        Camera3DController(state.mapWidth, state.mapHeight).apply {
            val player = state.player()
            when {
                state.isGhostPlayerMode -> {
                    isFollowingPlayer = false
                    centerOnWorld(state.ghost.x, state.ghost.y)
                }
                player != null && state.phase == GamePhase.COUNTDOWN -> enterCountdownFollow(player.x, player.y)
                else -> centerOnWorld(state.mapWidth / 2f, state.mapHeight / 3f)
            }
        }
    }
    val geometry3d = remember(matchKey) { lazy { DormSceneMeshBuilder.buildStaticMapGeometry(state) } }

    var renderTick by remember(matchKey) { mutableIntStateOf(0) }
    var latestSnapshot3d by remember(matchKey) { mutableStateOf<RenderSnapshot3D?>(null) }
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

    fun switchTo2D() {
        if (!is3DMode) return
        val viewport = camera3d.frame()
        camera.isFollowingGhost = camera3d.isFollowingGhost
        camera.isFollowingPlayer = camera3d.isFollowingPlayer
        camera.updateViewport(viewport.viewportWidth, viewport.viewportHeight, camera3d.targetX, camera3d.targetZ)
        camera.centerOnWorld(camera3d.targetX, camera3d.targetZ)
        is3DMode = false
    }

    fun toggleRenderMode() {
        if (is3DMode) {
            switchTo2D()
        } else if (gl3dSupported) {
            val viewport = camera3d.frame()
            camera3d.centerOnWorld(
                (viewport.viewportWidth * 0.5f - camera.offsetX) / camera.tilePx,
                (viewport.viewportHeight * 0.5f - camera.offsetY) / camera.tilePx
            )
            camera3d.isFollowingGhost = camera.isFollowingGhost
            camera3d.isFollowingPlayer = camera.isFollowingPlayer && state.player()?.isSleeping == false
            gl3dFallbackNotice = null
            glAttempt++
            is3DMode = true
        } else {
            gl3dFallbackNotice = "当前设备不支持 OpenGL ES 3.0，已切换为 2D 视角"
        }
    }

    val glRenderer = if (is3DMode) {
        val attempt = glAttempt
        remember(matchKey, attempt) {
            DormGlRenderer(context, geometry3d.value) {
                mainHandler.post {
                    if (is3DMode && glAttempt == attempt) {
                        switchTo2D()
                        gl3dFallbackNotice = "3D 渲染暂不可用，已切换为 2D 视角"
                    }
                }
            }
        }
    } else null
    val activeGlRenderer by rememberUpdatedState(glRenderer)

    LaunchedEffect(matchKey, gl3dSupported) {
        if (metaStore.prefer3DMode && !gl3dSupported) {
            gl3dFallbackNotice = "当前设备不支持 OpenGL ES 3.0，已切换为 2D 视角"
        }
    }

    LaunchedEffect(gl3dFallbackNotice) {
        if (gl3dFallbackNotice != null) {
            delay(4_000)
            gl3dFallbackNotice = null
        }
    }

    fun currentPreviewRange(): Pair<GridPos, Float>? = when (val active = inspector) {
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

    fun moveInput(dx: Float, dy: Float) {
        if (!state.isGhostPlayerMode && (abs(dx) > 0.05f || abs(dy) > 0.05f)) {
            camera.isFollowingGhost = false
            camera.isFollowingPlayer = true
            camera3d.isFollowingGhost = false
            camera3d.isFollowingPlayer = state.player()?.isSleeping == false
        }
        if (is3DMode) {
            val yaw = camera3d.yawDeg * (Math.PI / 180.0).toFloat()
            engine.setJoystick(dx * cos(yaw) + dy * sin(yaw), -dx * sin(yaw) + dy * cos(yaw))
        } else {
            engine.setJoystick(dx, dy)
        }
    }

    fun selectObservedRoom(room: RoomState?) {
        val ownerId = room?.ownerSurvivorId ?: return
        watchedSurvivorId = ownerId
        hudTick++
    }

    fun inspectTile(tile: GridPos?, directHit: ActiveInspector? = null) {
        val p = state.player()
        val room = p?.takeIf { it.isAlive && it.isSleeping }?.let { state.roomById(it.roomId) }
        val next = if (room == null) null else directHit ?: tile
            ?.takeIf { it in room.floorTiles && it != room.door.insidePos && it != room.bedPos }
            ?.let {
                if (room.buildingAt(it) != null) ActiveInspector.UpgradeBuilding(room.id, it)
                else ActiveInspector.BuildTile(room.id, it)
            }
        inspector = next
        selectedTile = if (next != null) tile else null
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
                        camera3d.isFollowingGhost = true
                        camera3d.centerOnWorld(state.ghost.x, state.ghost.y)
                    }
                    if (camera.isFollowingGhost && state.phase == GamePhase.PLAYING) {
                        camera.smoothFollowWorld(state.ghost.x, state.ghost.y, dt, responsiveness = 9.0f)
                    } else if (camera.isFollowingPlayer) {
                        val player = state.player()
                        if (player != null && !player.isSleeping && player.isAlive) {
                            camera.smoothFollowWorld(player.x, player.y, dt, responsiveness = 10.5f)
                        }
                    }
                    if (is3DMode) {
                        if (camera3d.isFollowingGhost && state.phase == GamePhase.PLAYING) {
                            camera3d.smoothFollowWorld(state.ghost.x, state.ghost.y, dt)
                        } else if (camera3d.isFollowingPlayer) {
                            val player = state.player()
                            if (player != null && !player.isSleeping && player.isAlive) {
                                camera3d.smoothFollowWorld(player.x, player.y, dt)
                            }
                        }
                        camera3d.stepSmooth(dt)
                        val snap = SnapshotBuilder3D.capture(
                            state, camera3d.frame(), animTime, selectedTile, currentPreviewRange(),
                            watchedSurvivorId.takeIf { state.isSpectatorMode }, bonuses.energyCostMultiplier
                        )
                        latestSnapshot3d = snap
                        activeGlRenderer?.updateSnapshot(snap)
                    }
                    if (state.isGhostPlayerMode) {
                        val follows = if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost
                        if (follows) soundSink.updateListener(state.ghost.x, state.ghost.y)
                        else if (is3DMode) soundSink.updateListener(camera3d.targetX, camera3d.targetZ)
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
                            val followsP = if (is3DMode) camera3d.isFollowingPlayer else camera.isFollowingPlayer
                            if (followsP && p != null && p.isAlive && !p.isSleeping) {
                                soundSink.updateListener(p.x, p.y)
                            } else if (is3DMode) {
                                soundSink.updateListener(camera3d.targetX, camera3d.targetZ)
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
    val previewRange = currentPreviewRange()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DormTokens.NightBg)
            .onSizeChanged { sz ->
                val focusX = if (state.isGhostPlayerMode) state.ghost.x else player?.x ?: (state.mapWidth / 2f)
                val focusY = if (state.isGhostPlayerMode) state.ghost.y else player?.y ?: (state.mapHeight / 3f)
                camera.updateViewport(sz.width.toFloat(), sz.height.toFloat(), focusX, focusY)
                camera3d.updateViewport(sz.width.toFloat(), sz.height.toFloat())
            }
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
                    moveInput(dx, dy)
                    return@onPreviewKeyEvent true
                }
                if (keyEvent.type == KeyEventType.KeyDown && (key == Key.Spacebar || key == Key.Enter)) {
                    if (engine.enterBedInCurrentRoom()) {
                        val r = engine.state.roomById(state.player()?.roomId)
                        if (r != null) {
                            camera.isFollowingPlayer = false
                            camera.centerOnWorld(r.centerX, r.centerY)
                            camera3d.isFollowingPlayer = false
                            camera3d.useLowAngleFollow = false
                            camera3d.smoothCenterOnWorld(r.centerX, r.centerY)
                        }
                        selectedTile = null
                        hudTick++
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
    ) {
        // 1. 全屏 3D OpenGL ES 3.0 视图或 2D 经典画布
        if (glRenderer != null) {
            DormGlView(
                renderer = glRenderer,
                camera = camera3d,
                ownedRoom = { state.roomById(state.player()?.roomId) },
                onPick = { hit, tap ->
                    if (state.isGhostPlayerMode) {
                        if (state.phase != GamePhase.PLAYING) return@DormGlView
                        val room = state.roomById(camera3d.pickObservedRoom(tap.x, tap.y, state.rooms))
                            ?: (hit as? WorldPick3D.Ground)?.let { GridPathfinder.findRoomAt(state, it.tile) }
                        if (room != null) {
                            val accepted = engine.commandGhostAttackRoom(room.id)
                            soundSink.play(if (accepted) SoundEffect.UI_CLICK else SoundEffect.UI_DENY)
                            hudTick++
                        }
                    } else if (state.isSpectatorMode) {
                        selectObservedRoom(state.roomById(camera3d.pickObservedRoom(tap.x, tap.y, state.rooms)))
                    } else {
                        when (hit) {
                            is WorldPick3D.Door -> {
                                soundSink.play(SoundEffect.UI_CLICK)
                                inspectTile(hit.tile, ActiveInspector.UpgradeDoor(hit.roomId))
                            }
                            is WorldPick3D.Bed -> {
                                soundSink.play(SoundEffect.UI_CLICK)
                                inspectTile(hit.tile, ActiveInspector.UpgradeBed(hit.roomId))
                            }
                            is WorldPick3D.Ground -> {
                                val nextTile = hit.tile
                                val owned = state.player()?.takeIf { it.isAlive && it.isSleeping }?.let { state.roomById(it.roomId) }
                                if (owned != null && nextTile in owned.floorTiles) soundSink.play(SoundEffect.UI_CLICK)
                                inspectTile(nextTile)
                            }
                            WorldPick3D.Miss -> inspectTile(null)
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Dorm3DOverlay(
                snapshot = {
                    @Suppress("UNUSED_VARIABLE")
                    val frame = renderTick
                    latestSnapshot3d
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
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
                                selectObservedRoom(GridPathfinder.findRoomAt(state, tilePos))
                                return@detectTapGestures
                            }

                            val p = state.player()
                            if (p == null || !p.isAlive || !p.isSleeping) {
                                inspectTile(null)
                                return@detectTapGestures
                            }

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
                                        inspectTile(tilePos, ActiveInspector.UpgradeDoor(ownedRoom.id))
                                    }
                                    isBedHit -> {
                                        soundSink.play(SoundEffect.UI_CLICK)
                                        inspectTile(tilePos, ActiveInspector.UpgradeBed(ownedRoom.id))
                                    }
                                    isDoorTile -> {
                                        soundSink.play(SoundEffect.UI_CLICK)
                                        inspectTile(tilePos, ActiveInspector.UpgradeDoor(ownedRoom.id))
                                    }
                                    tilePos in ownedRoom.floorTiles -> {
                                        soundSink.play(SoundEffect.UI_CLICK)
                                        inspectTile(tilePos)
                                    }
                                    else -> inspectTile(null)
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
                    val modeNotice = gl3dFallbackNotice
                    val huntHint = if (state.isGhostPlayerMode) ghostHuntHint(state) else null
                    if (modeNotice != null || latestAlert != null || huntHint != null) {
                        val danger = modeNotice == null && (latestAlert?.isDanger ?: (state.ghost.state == GhostState.ATTACKING_DOOR ||
                            state.ghost.stunTimer > 0f || state.ghost.rootTimer > 0f))
                        Surface(
                            color = (if (danger) DormTokens.DangerCrimson else DormTokens.CardSurface).copy(alpha = 0.84f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (danger) Color(0xFFFF8FA3) else DormTokens.BorderAccent.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = modeNotice ?: latestAlert?.message ?: huntHint.orEmpty(),
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (modeNotice != null || state.isGhostPlayerMode) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    } else if (is3DMode && state.phase == GamePhase.COUNTDOWN && player?.isAlive == true && !player.isSleeping && !state.isSpectatorMode) {
                        Surface(
                            color = DormTokens.CardSurface.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DormTokens.SafeGreen.copy(alpha = 0.75f))
                        ) {
                            Text(
                                text = if (camera3d.isFollowingPlayer && camera3d.useLowAngleFollow) {
                                    "3D 低机位跟随 · 请尽快进入空宿舍上床"
                                } else "请尽快进入空宿舍上床",
                                color = DormTokens.SafeGreen, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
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
                    camera3d = camera3d,
                    is3DMode = is3DMode,
                    onJump = { nx, ny ->
                        if (is3DMode) camera3d.jumpFromMiniMap(nx, ny) else camera.jumpFromMiniMap(nx, ny)
                    }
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
                        onMove = { dx, dy -> moveInput(dx, dy) }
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
                    onMove = { dx, dy -> moveInput(dx, dy) }
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                RenderModeControls(
                    is3DMode = is3DMode,
                    pitchLabel = camera3d.pitchPreset.label,
                    onToggle = ::toggleRenderMode,
                    onRotate = camera3d::stepRotateYaw,
                    onPitch = camera3d::cyclePitchPreset
                )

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
                                .clickable {
                                    if (is3DMode) camera3d.zoomCentered(0.82f) else camera.zoomCentered(0.82f)
                                },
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
                            text = if (is3DMode) {
                                "${(Camera3DController.DEFAULT_DISTANCE / camera3d.distance * 100f).roundToInt()}%"
                            } else "${(camera.zoom * 100).toInt()}%",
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
                                .clickable {
                                    if (is3DMode) camera3d.zoomCentered(1.22f) else camera.zoomCentered(1.22f)
                                },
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
                        isFollowing = if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost,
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
                            val follow = !(if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost)
                            camera.isFollowingGhost = follow
                            camera3d.isFollowingGhost = follow
                            if (follow) {
                                camera.centerOnWorld(state.ghost.x, state.ghost.y)
                                camera3d.smoothCenterOnWorld(state.ghost.x, state.ghost.y)
                            }
                            hudTick++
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
                                    camera3d.isFollowingPlayer = false
                                    camera3d.useLowAngleFollow = false
                                    camera3d.smoothCenterOnWorld(r.centerX, r.centerY)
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
                                camera3d.isFollowingGhost = false
                                camera3d.isFollowingPlayer = false
                                camera3d.smoothCenterOnWorld(playerRoom.centerX, playerRoom.centerY)
                            }
                        )
                    }

                    val followsGhost = if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost
                    DockIconTile(
                        iconRes = R.drawable.icon_action_ghost,
                        contentDesc = "追踪猛鬼",
                        badge = "L${state.ghost.level}",
                        bgColor = if (followsGhost) Color(0xEE451328) else DormTokens.CardElevated.copy(alpha = 0.92f),
                        borderColor = DormTokens.DangerCrimson.copy(alpha = if (followsGhost) 1f else 0.72f),
                        onClick = {
                            val follow = !(if (is3DMode) camera3d.isFollowingGhost else camera.isFollowingGhost)
                            camera.isFollowingPlayer = false
                            camera3d.isFollowingPlayer = false
                            camera.isFollowingGhost = follow
                            camera3d.isFollowingGhost = follow
                            if (follow) {
                                camera.centerOnWorld(state.ghost.x, state.ghost.y)
                                camera3d.smoothCenterOnWorld(state.ghost.x, state.ghost.y)
                            }
                            hudTick++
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
private fun RenderModeControls(
    is3DMode: Boolean,
    pitchLabel: String,
    onToggle: () -> Unit,
    onRotate: (Float) -> Unit,
    onPitch: () -> Unit
) {
    Surface(
        color = DormTokens.CardElevated.copy(alpha = 0.94f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.3.dp, DormTokens.EnergyCyan.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            CameraControl(if (is3DMode) "3D" else "2D → 3D", if (is3DMode) "切换为 2D" else "切换为 3D", onToggle, active = true)
            if (is3DMode) {
                CameraControl("⟲", "向左旋转 45 度", { onRotate(-45f) })
                CameraControl(pitchLabel, "切换镜头高度", onPitch, preset = true)
                CameraControl("⟳", "向右旋转 45 度", { onRotate(45f) })
            }
        }
    }
}

@Composable
private fun CameraControl(
    label: String,
    description: String,
    onClick: () -> Unit,
    active: Boolean = false,
    preset: Boolean = false
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    active -> DormTokens.EnergyCyan
                    preset -> DormTokens.NightBg
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = when {
                active -> DormTokens.NightBg
                preset -> DormTokens.GoldYellow
                else -> DormTokens.TextPrimary
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

