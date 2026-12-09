package com.mgss.haunteddorm.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class SoundEffect {
    COIN,
    BUILD,
    TURRET_FIRE,
    DOOR_SCRATCH,
    GHOST_ROAR,
    ALARM,
    VICTORY,
    DEFEAT
}

interface SoundSink {
    var isMuted: Boolean
    fun play(effect: SoundEffect)
}

object NoOpSoundSink : SoundSink {
    override var isMuted: Boolean = true
    override fun play(effect: SoundEffect) = Unit
}

/**
 * 程序化 PCM 本地音效合成器：
 * - 真机/Android 环境优先通过缓存 WAV + 单例 SoundPool 复用混音，杜绝每发子弹建线程/AudioTrack；
 * - 无 Context 或单元测试环境自动回退到有界单线程队列，静默降级。
 */
class SoundManager(
    initialMuted: Boolean = false,
    context: Context? = null
) : SoundSink {
    override var isMuted: Boolean = initialMuted

    private val sampleRate = 22050
    private val lastPlayTimeMs = mutableMapOf<SoundEffect, Long>()
    private val cacheDir: File? = context?.cacheDir?.let { File(it, "mgss_sfx") }

    private val clips: Map<SoundEffect, ShortArray> by lazy {
        mapOf(
            SoundEffect.COIN to synthTone(880f, 1180f, 0.08f, 0.22f),
            SoundEffect.BUILD to synthTone(420f, 680f, 0.10f, 0.30f),
            SoundEffect.TURRET_FIRE to synthTone(640f, 220f, 0.06f, 0.18f),
            SoundEffect.DOOR_SCRATCH to synthTone(150f, 75f, 0.12f, 0.32f),
            SoundEffect.GHOST_ROAR to synthTone(190f, 95f, 0.28f, 0.35f),
            SoundEffect.ALARM to synthTone(740f, 520f, 0.22f, 0.32f),
            SoundEffect.VICTORY to synthArpeggio(listOf(523f, 659f, 784f, 1046f), 0.36f),
            SoundEffect.DEFEAT to synthArpeggio(listOf(392f, 330f, 261f, 196f), 0.42f)
        )
    }

    private var soundPool: SoundPool? = null
    private val soundIds = mutableMapOf<SoundEffect, Int>()
    private val loadedSoundIds = mutableSetOf<Int>()
    @Volatile
    private var poolInitialized = false

    private val fallbackExecutor: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(
            1, 1, 30L, TimeUnit.SECONDS,
            ArrayBlockingQueue(2),
            { r -> Thread(r, "mgss-sfx-worker").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy()
        )
    }

    init {
        if (cacheDir != null) {
            fallbackExecutor.execute { initSoundPool(cacheDir) }
        }
    }

    private fun initSoundPool(dir: File) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    synchronized(loadedSoundIds) { loadedSoundIds.add(sampleId) }
                }
            }
            for ((effect, pcm) in clips) {
                val wavFile = File(dir, "${effect.name.lowercase()}.wav")
                if (!wavFile.exists() || wavFile.length() < 44L) {
                    writeWavFile(wavFile, pcm, sampleRate)
                }
                val sid = pool.load(wavFile.absolutePath, 1)
                soundIds[effect] = sid
            }
            soundPool = pool
            poolInitialized = true
        }
    }

    override fun play(effect: SoundEffect) {
        if (isMuted) return
        val now = System.currentTimeMillis()
        val prev = lastPlayTimeMs[effect] ?: 0L
        val minInterval = when (effect) {
            SoundEffect.TURRET_FIRE -> 180L
            SoundEffect.COIN -> 250L
            SoundEffect.DOOR_SCRATCH -> 300L
            else -> 120L
        }
        if (now - prev < minInterval) return
        lastPlayTimeMs[effect] = now

        val pool = soundPool
        val sid = soundIds[effect]
        if (poolInitialized && pool != null && sid != null) {
            val ready = synchronized(loadedSoundIds) { sid in loadedSoundIds }
            if (ready) {
                pool.play(sid, 0.85f, 0.85f, 1, 0, 1.0f)
                return
            }
        }
        if (cacheDir != null) return

        val pcm = runCatching { clips[effect] }.getOrNull() ?: return
        fallbackExecutor.execute {
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((pcm.size * 1000L / sampleRate) + 40L)
                track.stop()
                track.release()
            }
        }
    }

    fun release() {
        runCatching { soundPool?.release() }
        soundPool = null
        poolInitialized = false
        fallbackExecutor.shutdownNow()
    }

    private fun writeWavFile(file: File, pcm: ShortArray, rate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // mono
            putInt(rate)
            putInt(rate * 2)
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in pcm) body.putShort(sample)
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(body.array())
        }
    }

    private fun synthTone(startHz: Float, endHz: Float, durationSec: Float, volume: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / sampleRate
            val env = exp(-t * 4.5f)
            out[i] = (sin(phase) * env * volume * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthArpeggio(notes: List<Float>, durationSec: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        val seg = (count / notes.size).coerceAtLeast(1)
        var phase = 0.0
        for (i in 0 until count) {
            val noteIdx = (i / seg).coerceAtMost(notes.lastIndex)
            val localT = (i % seg).toFloat() / seg
            phase += 2.0 * PI * notes[noteIdx] / sampleRate
            val env = exp(-localT * 3.0f)
            out[i] = (sin(phase) * env * 0.28f * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
