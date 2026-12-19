package com.mgss.haunteddorm.ui.gl3d

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mgss.haunteddorm.game.model.RoomState
import kotlinx.coroutines.delay
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import kotlin.math.atan2
import kotlin.math.hypot

fun isOpenGlEs30Supported(context: Context): Boolean =
    (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
        ?.deviceConfigurationInfo?.reqGlEsVersion?.let { it >= 0x00030000 } == true

private class DormSurfaceView(context: Context, private val renderer: DormGlRenderer) : GLSurfaceView(context) {
    private var active = true

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setEGLConfigChooser { egl, display ->
            val configs = arrayOfNulls<javax.microedition.khronos.egl.EGLConfig>(1)
            val count = IntArray(1)
            val config = listOf(24, 16).firstNotNullOfOrNull { depth ->
                val attributes = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                    0x3040, 0x0040, // EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT
                    EGL10.EGL_NONE
                )
                configs[0] = null
                if (egl.eglChooseConfig(display, attributes, configs, 1, count) && count[0] > 0) configs[0] else null
            }
            checkNotNull(config) { "No OpenGL ES 3.0 window configuration with a depth buffer" }
        }
        setEGLWindowSurfaceFactory(object : GLSurfaceView.EGLWindowSurfaceFactory {
            override fun createWindowSurface(
                egl: EGL10, display: EGLDisplay, config: javax.microedition.khronos.egl.EGLConfig, window: Any
            ): EGLSurface? {
                return try {
                    egl.eglCreateWindowSurface(display, config, window, null)
                } catch (error: IllegalArgumentException) {
                    // Android may detach the native window while switching modes or backgrounds.
                    null
                }
            }

            override fun destroySurface(egl: EGL10, display: EGLDisplay, surface: EGLSurface) {
                egl.eglDestroySurface(display, surface)
            }
        })
        setRenderer(renderer)
        bindRenderThreadErrors()
        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        renderer.bindRenderRequester {
            if (active) requestRender()
        }
        // The Compose parent consumes game gestures and retains keyboard focus.
        isFocusable = false
        isFocusableInTouchMode = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        bindRenderThreadErrors()
        renderer.bindRenderRequester {
            if (active) requestRender()
        }
        requestRender()
    }

    private fun bindRenderThreadErrors() {
        // GLSurfaceView drains queued events before it attempts to initialize EGL.
        queueEvent {
            Thread.currentThread().uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error ->
                renderer.reportError(error)
            }
        }
    }

    fun release() {
        setActive(false)
        renderer.bindRenderRequester(null)
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (value) {
            onResume()
            requestRender()
        } else {
            onPause()
        }
    }
}

@Composable
fun DormGlView(
    renderer: DormGlRenderer,
    camera: Camera3DController,
    ownedRoom: () -> RoomState?,
    onPick: (WorldPick3D, Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val owner = LocalLifecycleOwner.current
    val currentRoom by rememberUpdatedState(ownedRoom)
    val currentPick by rememberUpdatedState(onPick)
    var view by remember(renderer) { mutableStateOf<DormSurfaceView?>(null) }
    var resumed by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }

    DisposableEffect(owner, view) {
        val boundView = view
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    boundView?.setActive(true)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                    boundView?.setActive(false)
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        boundView?.setActive(resumed)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            boundView?.setActive(false)
        }
    }

    LaunchedEffect(renderer, resumed) {
        if (resumed) {
            delay(8_000)
            if (!renderer.hasRenderedFrame) renderer.reportError(IllegalStateException("EGL did not present a frame"))
        }
    }

    Box(modifier = modifier.onSizeChanged { camera.updateViewport(it.width.toFloat(), it.height.toFloat()) }) {
        key(renderer) {
            AndroidView(
                factory = { context ->
                    try {
                        DormSurfaceView(context, renderer).also { view = it }
                    } catch (error: RuntimeException) {
                        renderer.reportError(error)
                        View(context)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                onReset = null,
                onRelease = { (it as? DormSurfaceView)?.release() }
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(camera) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val change = event.changes.firstOrNull() ?: continue
                                val delta = change.scrollDelta.y
                                if (delta != 0f) {
                                    camera.zoomBy(if (delta < 0f) 1.14f else 0.88f)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
                .pointerInput(camera) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var prevSingle = downPos
                        var prevTimeMs = down.uptimeMillis
                        var movedBeyondSlop = false
                        var hadMultiTouch = false
                        var prevSpan = 0f
                        var prevAngle = 0f
                        var velX = 0f
                        var velY = 0f
                        var lastMoveMs = down.uptimeMillis

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                val upMs = event.changes.firstOrNull()?.uptimeMillis ?: lastMoveMs
                                if (!movedBeyondSlop && !hadMultiTouch) {
                                    currentPick(camera.pickWorld(downPos.x, downPos.y, currentRoom()), downPos)
                                } else if (movedBeyondSlop && !hadMultiTouch && upMs - lastMoveMs <= 90L) {
                                    camera.flingByScreen(velX, velY)
                                }
                                break
                            }

                            if (pressed.size == 1) {
                                val cur = pressed[0]
                                val pos = cur.position
                                val dtSec = ((cur.uptimeMillis - prevTimeMs).coerceAtLeast(1L)) / 1000f
                                if (hadMultiTouch || prevSpan > 0f) {
                                    // Avoid pan jump or stale fling when lifting one of two fingers
                                    prevSingle = pos
                                    prevTimeMs = cur.uptimeMillis
                                    prevSpan = 0f
                                    velX = 0f
                                    velY = 0f
                                    continue
                                }
                                val dx = pos.x - prevSingle.x
                                val dy = pos.y - prevSingle.y
                                if (!movedBeyondSlop && (pos - downPos).getDistance() > touchSlop) {
                                    movedBeyondSlop = true
                                }
                                if (movedBeyondSlop && (dx != 0f || dy != 0f)) {
                                    camera.panByScreen(dx, dy)
                                    val instVx = dx / dtSec
                                    val instVy = dy / dtSec
                                    velX = velX * 0.45f + instVx * 0.55f
                                    velY = velY * 0.45f + instVy * 0.55f
                                    lastMoveMs = cur.uptimeMillis
                                    cur.consume()
                                }
                                prevSingle = pos
                                prevTimeMs = cur.uptimeMillis
                            } else {
                                hadMultiTouch = true
                                movedBeyondSlop = true
                                velX = 0f
                                velY = 0f
                                val p0 = pressed[0].position
                                val p1 = pressed[1].position
                                val span = hypot(p1.x - p0.x, p1.y - p0.y)
                                val angle = atan2(p1.y - p0.y, p1.x - p0.x) / DEG_TO_RAD
                                if (prevSpan > 1f && span > 1f) {
                                    camera.zoomBy(span / prevSpan)
                                    val deltaAngle = ((angle - prevAngle + 540f) % 360f) - 180f
                                    if (kotlin.math.abs(deltaAngle) < 45f) {
                                        camera.rotateYawBy(deltaAngle)
                                    }
                                    pressed.forEach { it.consume() }
                                }
                                prevSpan = span
                                prevAngle = angle
                                prevTimeMs = pressed[0].uptimeMillis
                            }
                        }
                    }
                }
        )
    }
}
