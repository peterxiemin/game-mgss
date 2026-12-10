package com.mgss.haunteddorm.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.mgss.haunteddorm.R
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.random.Random

enum class SoundEffect {
    MATCH_START,
    COUNTDOWN_TICK,
    BED_SLEEP,
    COIN,
    BUILD,
    UPGRADE,
    UPGRADE_MAX,
    TURRET_FIRE,
    TECH_ATTACK,
    DOOR_SCRATCH,
    DOOR_BREAK,
    GHOST_ROAR,
    GHOST_SKILL,
    ALARM,
    SURVIVOR_ELIMINATED,
    REPAIR,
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
 * 纯 Kotlin 变体随机选择器（支持 JVM 单测）：
 * 当变体数 > 1 时，保证不会连续两次返回相同索引。
 */
object SoundVariantSelector {
    fun pickVariantIndex(
        variantCount: Int,
        lastIndex: Int?,
        random: Random = Random.Default
    ): Int {
        if (variantCount <= 1) return 0
        if (lastIndex == null || lastIndex !in 0 until variantCount) {
            return random.nextInt(variantCount)
        }
        val offset = random.nextInt(variantCount - 1)
        return if (offset >= lastIndex) offset + 1 else offset
    }
}

data class SoundSpec(
    val resIds: List<Int>,
    val volume: Float,
    val minIntervalMs: Long,
    val pitchJitter: Float
)

/**
 * 多变体恐怖音效资源目录：映射每个游戏环节至对应的 `res/raw/sfx_*.wav` 与混音参数。
 */
object SoundCatalog {
    val specs: Map<SoundEffect, SoundSpec> = mapOf(
        SoundEffect.MATCH_START to SoundSpec(
            resIds = listOf(R.raw.sfx_start_bell, R.raw.sfx_start_wind, R.raw.sfx_start_heartbeat),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.COUNTDOWN_TICK to SoundSpec(
            resIds = listOf(R.raw.sfx_countdown_tick),
            volume = 0.62f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.BED_SLEEP to SoundSpec(
            resIds = listOf(R.raw.sfx_sleep_lock_1, R.raw.sfx_sleep_lock_2),
            volume = 0.78f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.COIN to SoundSpec(
            resIds = listOf(R.raw.sfx_coin),
            volume = 0.65f,
            minIntervalMs = 200L,
            pitchJitter = 0.0f
        ),
        SoundEffect.BUILD to SoundSpec(
            resIds = listOf(R.raw.sfx_build_1, R.raw.sfx_build_2),
            volume = 0.78f,
            minIntervalMs = 120L,
            pitchJitter = 0.04f
        ),
        SoundEffect.UPGRADE to SoundSpec(
            resIds = listOf(R.raw.sfx_upgrade_1, R.raw.sfx_upgrade_2, R.raw.sfx_upgrade_3),
            volume = 0.85f,
            minIntervalMs = 90L,
            pitchJitter = 0.04f
        ),
        SoundEffect.UPGRADE_MAX to SoundSpec(
            resIds = listOf(R.raw.sfx_upgrade_max),
            volume = 0.85f,
            minIntervalMs = 90L,
            pitchJitter = 0.0f
        ),
        SoundEffect.TURRET_FIRE to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_turret_1, R.raw.sfx_attack_turret_2, R.raw.sfx_attack_turret_3),
            volume = 0.48f,
            minIntervalMs = 160L,
            pitchJitter = 0.04f
        ),
        SoundEffect.TECH_ATTACK to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_tech_1, R.raw.sfx_attack_tech_2, R.raw.sfx_attack_tech_3),
            volume = 0.85f,
            minIntervalMs = 220L,
            pitchJitter = 0.04f
        ),
        SoundEffect.DOOR_SCRATCH to SoundSpec(
            resIds = listOf(R.raw.sfx_door_scratch_1, R.raw.sfx_door_scratch_2, R.raw.sfx_door_scratch_3),
            volume = 0.85f,
            minIntervalMs = 280L,
            pitchJitter = 0.04f
        ),
        SoundEffect.DOOR_BREAK to SoundSpec(
            resIds = listOf(R.raw.sfx_door_break_1, R.raw.sfx_door_break_2),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.GHOST_ROAR to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_roar_1, R.raw.sfx_ghost_roar_2, R.raw.sfx_ghost_roar_3),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.GHOST_SKILL to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_skill_1, R.raw.sfx_ghost_skill_2),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.ALARM to SoundSpec(
            resIds = listOf(R.raw.sfx_alarm_1, R.raw.sfx_alarm_2),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.SURVIVOR_ELIMINATED to SoundSpec(
            resIds = listOf(R.raw.sfx_eliminated_1, R.raw.sfx_eliminated_2),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.REPAIR to SoundSpec(
            resIds = listOf(R.raw.sfx_repair),
            volume = 0.78f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.VICTORY to SoundSpec(
            resIds = listOf(R.raw.sfx_victory),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        ),
        SoundEffect.DEFEAT to SoundSpec(
            resIds = listOf(R.raw.sfx_defeat),
            volume = 0.95f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f
        )
    )

    fun specFor(effect: SoundEffect): SoundSpec = specs.getValue(effect)
}

/**
 * 恐怖音效管理器：
 * - 真机/Android 环境通过 `SoundPool` 异步预加载 36 个 `res/raw` 恐怖音效并支持变体轮换、音高微调与冷启动待播补发；
 * - 无 Context 或单元测试环境安全静默降级。
 */
class SoundManager(
    initialMuted: Boolean = false,
    context: Context? = null
) : SoundSink {
    @Volatile
    override var isMuted: Boolean = initialMuted

    private val appContext: Context? = context?.applicationContext
    private val lock = Any()
    private val lastPlayTimeMs = mutableMapOf<SoundEffect, Long>()
    private val lastVariantIdx = mutableMapOf<SoundEffect, Int>()
    private val effectSampleIds = mutableMapOf<SoundEffect, List<Int>>()
    private val sampleIdToEffect = mutableMapOf<Int, SoundEffect>()
    private val loadedSampleIds = mutableSetOf<Int>()
    private var pendingEffect: Pair<SoundEffect, Long>? = null

    @Volatile
    private var soundPool: SoundPool? = null

    @Volatile
    private var poolInitialized = false

    private val initExecutor: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(
            1, 1, 30L, TimeUnit.SECONDS,
            ArrayBlockingQueue(2),
            { r -> Thread(r, "mgss-sfx-loader").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy()
        )
    }

    init {
        if (appContext != null) {
            initExecutor.execute { initSoundPool(appContext) }
        }
    }

    private fun initSoundPool(ctx: Context) {
        runCatching {
            val pool = SoundPool.Builder()
                .setMaxStreams(8)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()

            pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
                if (status != 0) return@setOnLoadCompleteListener
                var replayEffect: SoundEffect? = null
                synchronized(lock) {
                    loadedSampleIds.add(sampleId)
                    val effect = sampleIdToEffect[sampleId]
                    val pending = pendingEffect
                    if (effect != null && pending != null && pending.first == effect) {
                        val ageMs = System.currentTimeMillis() - pending.second
                        if (ageMs in 0L..1500L && !isMuted) {
                            replayEffect = effect
                        }
                        pendingEffect = null
                    }
                }
                replayEffect?.let { eff ->
                    playLoadedSample(loadedPool, eff, sampleId)
                }
            }

            val loadedMap = mutableMapOf<SoundEffect, List<Int>>()
            val reverseMap = mutableMapOf<Int, SoundEffect>()
            for (effect in SoundEffect.entries) {
                val spec = SoundCatalog.specFor(effect)
                val sids = spec.resIds.map { resId ->
                    val sid = pool.load(ctx, resId, 1)
                    reverseMap[sid] = effect
                    sid
                }
                loadedMap[effect] = sids
            }

            synchronized(lock) {
                effectSampleIds.clear()
                effectSampleIds.putAll(loadedMap)
                sampleIdToEffect.clear()
                sampleIdToEffect.putAll(reverseMap)
                soundPool = pool
                poolInitialized = true
            }
        }
    }

    override fun play(effect: SoundEffect) {
        if (isMuted || appContext == null) return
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
                pendingEffect = effect to now
                return
            }

            val allIds = effectSampleIds[effect].orEmpty()
            val readyIds = allIds.filter { it in loadedSampleIds }
            if (readyIds.isEmpty()) {
                pendingEffect = effect to now
                return
            }

            val prevIdx = lastVariantIdx[effect]
            val pickedIdx = SoundVariantSelector.pickVariantIndex(readyIds.size, prevIdx)
            lastVariantIdx[effect] = pickedIdx
            chosenSampleId = readyIds[pickedIdx]
        }

        if (poolSnapshot != null && chosenSampleId != null) {
            playLoadedSample(poolSnapshot, effect, chosenSampleId)
        }
    }

    private fun playLoadedSample(pool: SoundPool, effect: SoundEffect, sampleId: Int) {
        val spec = SoundCatalog.specFor(effect)
        val rate = if (spec.pitchJitter > 0f) {
            val delta = (Random.Default.nextFloat() * 2f - 1f) * spec.pitchJitter
            (1.0f + delta).coerceIn(0.85f, 1.15f)
        } else {
            1.0f
        }
        pool.play(sampleId, spec.volume, spec.volume, 1, 0, rate)
    }

    fun release() {
        synchronized(lock) {
            runCatching { soundPool?.release() }
            soundPool = null
            poolInitialized = false
            pendingEffect = null
            loadedSampleIds.clear()
            effectSampleIds.clear()
            sampleIdToEffect.clear()
        }
        initExecutor.shutdownNow()
    }
}
