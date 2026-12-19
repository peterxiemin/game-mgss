package com.mgss.haunteddorm.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.random.Random

private data class PendingPlay(
    val effect: SoundEffect,
    val leftGain: Float,
    val rightGain: Float,
    val timestampMs: Long
)

/**
 * 沉浸式恐怖音频引擎：
 * - 16 路并发 `SoundPool` 预加载全部 58 个 44.1kHz OGG 音效，支持空间立体声衰减、优先级与变体轮换；
 * - 双轨无缝循环 `MediaPlayer`（主氛围 BGM + 危机心跳叠层），支持切歌平滑淡入、动态危机混音与震撼音效闪避 (Ducking)；
 * - 完整处理前后台生命周期暂停/恢复，无 Context 或 JVM 单元测试环境安全静默降级。
 */
class SoundManager(
    initialMuted: Boolean = false,
    initialSfxEnabled: Boolean = true,
    initialBgmEnabled: Boolean = true,
    initialSfxVolume: Float = 0.90f,
    initialBgmVolume: Float = 0.75f,
    context: Context? = null
) : SoundSink {

    @Volatile
    private var _isMuted: Boolean = initialMuted
    override var isMuted: Boolean
        get() = _isMuted
        set(value) {
            _isMuted = value
            applyBgmVolumesNow()
        }

    @Volatile
    private var _isSfxEnabled: Boolean = initialSfxEnabled
    override var isSfxEnabled: Boolean
        get() = _isSfxEnabled
        set(value) {
            _isSfxEnabled = value
        }

    @Volatile
    private var _isBgmEnabled: Boolean = initialBgmEnabled
    override var isBgmEnabled: Boolean
        get() = _isBgmEnabled
        set(value) {
            _isBgmEnabled = value
            applyBgmVolumesNow()
        }

    @Volatile
    private var _sfxVolume: Float = initialSfxVolume.coerceIn(0f, 1f)
    override var sfxVolume: Float
        get() = _sfxVolume
        set(value) {
            _sfxVolume = value.coerceIn(0f, 1f)
        }

    @Volatile
    private var _bgmVolume: Float = initialBgmVolume.coerceIn(0f, 1f)
    override var bgmVolume: Float
        get() = _bgmVolume
        set(value) {
            _bgmVolume = value.coerceIn(0f, 1f)
            applyBgmVolumesNow()
        }

    private val appContext: Context? = context?.applicationContext
    private val lock = Any()
    private val bgmLock = Any()

    private val lastPlayTimeMs = mutableMapOf<SoundEffect, Long>()
    private val lastVariantIdx = mutableMapOf<SoundEffect, Int>()
    private val effectSampleIds = mutableMapOf<SoundEffect, List<Int>>()
    private val sampleIdToEffect = mutableMapOf<Int, SoundEffect>()
    private val loadedSampleIds = mutableSetOf<Int>()
    private val pendingPlays = ArrayDeque<PendingPlay>()

    @Volatile
    private var listenerX: Float = 9f
    @Volatile
    private var listenerY: Float = 10f

    @Volatile
    private var soundPool: SoundPool? = null
    @Volatile
    private var poolInitialized = false
    @Volatile
    private var released = false
    @Volatile
    private var appPaused = false

    // BGM & Adaptive Tension Layer
    private var currentTrack: BgmTrack = BgmTrack.NONE
    private var bgmPlayer: MediaPlayer? = null
    private var tensionPlayer: MediaPlayer? = null
    private var currentBgmFade: Float = 0f
    private var currentTensionSmoothed: Float = 0f
    private var targetTension: Float = 0f
    private var duckLevel: Float = 0f // 0..0.40 reduction during dramatic SFX

    private val initExecutor: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(
            1, 1, 30L, TimeUnit.SECONDS,
            ArrayBlockingQueue(4),
            { r -> Thread(r, "mgss-sfx-loader").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy()
        )
    }

    private val mixScheduler: ScheduledExecutorService? = if (appContext != null) {
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "mgss-bgm-mixer").apply { isDaemon = true }
        }
    } else {
        null
    }

    init {
        if (appContext != null) {
            initExecutor.execute { initSoundPool(appContext) }
            mixScheduler?.scheduleWithFixedDelay(
                { runCatching { tickBgmMixer() } },
                60L,
                60L,
                TimeUnit.MILLISECONDS
            )
        }
    }

    private fun initSoundPool(ctx: Context) {
        runCatching { Thread.sleep(300L) }
        runCatching {
            val pool = SoundPool.Builder()
                .setMaxStreams(16)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()

            pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
                if (status != 0 || released) return@setOnLoadCompleteListener
                val toReplay = mutableListOf<PendingPlay>()
                synchronized(lock) {
                    loadedSampleIds.add(sampleId)
                    val effect = sampleIdToEffect[sampleId] ?: return@setOnLoadCompleteListener
                    val now = System.currentTimeMillis()
                    val iter = pendingPlays.iterator()
                    while (iter.hasNext()) {
                        val p = iter.next()
                        val age = now - p.timestampMs
                        if (age !in 0L..1800L) {
                            iter.remove()
                        } else if (p.effect == effect) {
                            iter.remove()
                            if (!_isMuted && _isSfxEnabled) {
                                toReplay.add(p)
                            }
                        }
                    }
                }
                for (p in toReplay) {
                    playLoadedSample(loadedPool, p.effect, sampleId, p.leftGain, p.rightGain)
                }
            }

            val loadedMap = mutableMapOf<SoundEffect, List<Int>>()
            val reverseMap = mutableMapOf<Int, SoundEffect>()
            for (effect in SoundEffect.entries) {
                val spec = SoundCatalog.specFor(effect)
                val sids = spec.resIds.map { resId ->
                    val sid = pool.load(ctx, resId, spec.priority)
                    reverseMap[sid] = effect
                    sid
                }
                loadedMap[effect] = sids
            }

            synchronized(lock) {
                if (released) {
                    runCatching { pool.release() }
                    return
                }
                effectSampleIds.clear()
                effectSampleIds.putAll(loadedMap)
                sampleIdToEffect.clear()
                sampleIdToEffect.putAll(reverseMap)
                soundPool = pool
                poolInitialized = true
            }
        }
    }

    override fun updateListener(worldX: Float, worldY: Float) {
        listenerX = worldX
        listenerY = worldY
    }

    override fun play(effect: SoundEffect) {
        playInternal(effect, leftSpatial = 1f, rightSpatial = 1f)
    }

    override fun playAt(effect: SoundEffect, worldX: Float, worldY: Float, intensity: Float) {
        val spec = SoundCatalog.specFor(effect)
        val mix = SpatialAudioMixer.compute(
            sourceX = worldX,
            sourceY = worldY,
            listenerX = listenerX,
            listenerY = listenerY,
            falloff = spec.spatialFalloff,
            minFloorGain = spec.minSpatialGain
        )
        val clampedIntensity = intensity.coerceIn(0f, 1.25f)
        val lGain = (mix.leftGain * clampedIntensity).coerceIn(0f, 1f)
        val rGain = (mix.rightGain * clampedIntensity).coerceIn(0f, 1f)
        if (max(lGain, rGain) < 0.04f) return
        playInternal(effect, lGain, rGain)
    }

    private fun playInternal(effect: SoundEffect, leftSpatial: Float, rightSpatial: Float) {
        if (released || appPaused || _isMuted || !_isSfxEnabled || _sfxVolume <= 0.005f || appContext == null) return
        val spec = SoundCatalog.specFor(effect)
        val now = System.currentTimeMillis()

        val chosenSampleId: Int?
        val poolSnapshot: SoundPool?
        synchronized(lock) {
            val prev = lastPlayTimeMs[effect] ?: 0L
            if (now - prev < spec.minIntervalMs) return
            lastPlayTimeMs[effect] = now

            poolSnapshot = soundPool
            if (!poolInitialized || poolSnapshot == null) {
                enqueuePendingLocked(PendingPlay(effect, leftSpatial, rightSpatial, now))
                return
            }

            val allIds = effectSampleIds[effect].orEmpty()
            val readyIds = allIds.filter { it in loadedSampleIds }
            if (readyIds.isEmpty()) {
                enqueuePendingLocked(PendingPlay(effect, leftSpatial, rightSpatial, now))
                return
            }

            val prevIdx = lastVariantIdx[effect]
            val pickedIdx = SoundVariantSelector.pickVariantIndex(readyIds.size, prevIdx)
            lastVariantIdx[effect] = pickedIdx
            chosenSampleId = readyIds[pickedIdx]
        }

        if (spec.ducksBgm) {
            synchronized(bgmLock) {
                duckLevel = max(duckLevel, 0.38f)
            }
        }

        if (poolSnapshot != null && chosenSampleId != null) {
            playLoadedSample(poolSnapshot, effect, chosenSampleId, leftSpatial, rightSpatial)
        }
    }

    private fun enqueuePendingLocked(item: PendingPlay) {
        while (pendingPlays.size >= 2) {
            pendingPlays.removeFirst()
        }
        pendingPlays.addLast(item)
    }

    private fun playLoadedSample(
        pool: SoundPool,
        effect: SoundEffect,
        sampleId: Int,
        leftSpatial: Float,
        rightSpatial: Float
    ) {
        val spec = SoundCatalog.specFor(effect)
        val rate = if (spec.pitchJitter > 0f) {
            val delta = (Random.Default.nextFloat() * 2f - 1f) * spec.pitchJitter
            (1.0f + delta).coerceIn(0.85f, 1.15f)
        } else {
            1.0f
        }
        val base = spec.volume * _sfxVolume
        val leftVol = (base * leftSpatial).coerceIn(0f, 1f)
        val rightVol = (base * rightSpatial).coerceIn(0f, 1f)
        if (max(leftVol, rightVol) < 0.01f) return
        pool.play(sampleId, leftVol, rightVol, spec.priority, 0, rate)
    }

    override fun setBgm(track: BgmTrack) {
        val ctx = appContext ?: return
        synchronized(bgmLock) {
            if (released || currentTrack == track) return
            currentTrack = track
            if (track != BgmTrack.BATTLE) {
                targetTension = 0f
            }
            initExecutor.execute { switchBgmOnWorker(ctx, track) }
        }
    }

    override fun setTension(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        synchronized(bgmLock) {
            targetTension = if (currentTrack == BgmTrack.BATTLE) clamped else 0f
        }
    }

    private fun switchBgmOnWorker(ctx: Context, track: BgmTrack) {
        synchronized(bgmLock) {
            if (released || currentTrack != track) return
            releaseMediaPlayerSafely(bgmPlayer)
            bgmPlayer = null
            currentBgmFade = 0f

            if (track == BgmTrack.NONE) {
                releaseMediaPlayerSafely(tensionPlayer)
                tensionPlayer = null
                currentTensionSmoothed = 0f
                return
            }

            val resId = SoundCatalog.bgmResIds[track] ?: return
            bgmPlayer = createLoopingPlayer(ctx, resId)
            if (track == BgmTrack.BATTLE) {
                if (tensionPlayer == null) {
                    tensionPlayer = createLoopingPlayer(ctx, SoundCatalog.dangerHeartbeatResId)
                }
            } else {
                releaseMediaPlayerSafely(tensionPlayer)
                tensionPlayer = null
                currentTensionSmoothed = 0f
            }

            applyBgmPlaybackStateLocked()
        }
    }

    private fun createLoopingPlayer(ctx: Context, resId: Int): MediaPlayer? {
        return runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            ctx.resources.openRawResourceFd(resId).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.prepare()
            mp
        }.getOrNull()
    }

    private fun tickBgmMixer() {
        synchronized(bgmLock) {
            if (released) return
            val active = !appPaused && !_isMuted && _isBgmEnabled && _bgmVolume > 0.005f && currentTrack != BgmTrack.NONE
            val targetFade = if (active) 1f else 0f
            currentBgmFade += (targetFade - currentBgmFade) * 0.16f
            if (kotlin.math.abs(targetFade - currentBgmFade) < 0.005f) currentBgmFade = targetFade

            val desiredTension = if (active && currentTrack == BgmTrack.BATTLE) targetTension else 0f
            val tensionRate = if (desiredTension > currentTensionSmoothed) 0.22f else 0.10f
            currentTensionSmoothed += (desiredTension - currentTensionSmoothed) * tensionRate
            if (kotlin.math.abs(desiredTension - currentTensionSmoothed) < 0.005f) {
                currentTensionSmoothed = desiredTension
            }

            if (duckLevel > 0f) {
                duckLevel = max(0f, duckLevel - 0.025f)
            }

            applyBgmPlaybackStateLocked()
        }
    }

    private fun applyBgmVolumesNow() {
        synchronized(bgmLock) {
            if (released) return
            applyBgmPlaybackStateLocked()
        }
    }

    private fun applyBgmPlaybackStateLocked() {
        val audible = !appPaused && !_isMuted && _isBgmEnabled && _bgmVolume > 0.005f
        val duckMult = 1f - duckLevel

        val mainMp = bgmPlayer
        if (mainMp != null) {
            val mainBase = if (currentTrack == BgmTrack.LOBBY) 0.44f else 0.36f
            val vol = if (audible) (mainBase * _bgmVolume * currentBgmFade * duckMult).coerceIn(0f, 1f) else 0f
            runCatching {
                mainMp.setVolume(vol, vol)
                if (audible && currentBgmFade > 0.005f) {
                    if (!mainMp.isPlaying) mainMp.start()
                } else if (mainMp.isPlaying) {
                    mainMp.pause()
                }
            }
        }

        val tensMp = tensionPlayer
        if (tensMp != null) {
            val tVol = if (audible && currentTrack == BgmTrack.BATTLE) {
                (0.56f * _bgmVolume * currentTensionSmoothed * (1f - duckLevel * 0.35f)).coerceIn(0f, 1f)
            } else {
                0f
            }
            runCatching {
                tensMp.setVolume(tVol, tVol)
                if (audible && tVol > 0.01f) {
                    if (!tensMp.isPlaying) tensMp.start()
                } else if (tensMp.isPlaying) {
                    tensMp.pause()
                }
            }
        }
    }

    override fun onAppPause() {
        appPaused = true
        synchronized(lock) {
            runCatching { soundPool?.autoPause() }
        }
        synchronized(bgmLock) {
            runCatching { if (bgmPlayer?.isPlaying == true) bgmPlayer?.pause() }
            runCatching { if (tensionPlayer?.isPlaying == true) tensionPlayer?.pause() }
        }
    }

    override fun onAppResume() {
        if (released) return
        appPaused = false
        synchronized(lock) {
            runCatching { soundPool?.autoResume() }
        }
        applyBgmVolumesNow()
    }

    private fun releaseMediaPlayerSafely(mp: MediaPlayer?) {
        if (mp == null) return
        runCatching {
            if (mp.isPlaying) mp.stop()
            mp.release()
        }
    }

    fun release() {
        released = true
        synchronized(lock) {
            runCatching { soundPool?.release() }
            soundPool = null
            poolInitialized = false
            pendingPlays.clear()
            loadedSampleIds.clear()
            effectSampleIds.clear()
            sampleIdToEffect.clear()
        }
        synchronized(bgmLock) {
            releaseMediaPlayerSafely(bgmPlayer)
            bgmPlayer = null
            releaseMediaPlayerSafely(tensionPlayer)
            tensionPlayer = null
            currentTrack = BgmTrack.NONE
        }
        mixScheduler?.shutdownNow()
        initExecutor.shutdownNow()
    }
}
