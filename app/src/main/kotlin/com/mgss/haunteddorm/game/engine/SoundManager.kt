package com.mgss.haunteddorm.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.mgss.haunteddorm.R
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GameState
import com.mgss.haunteddorm.game.model.GhostState
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

enum class SoundEffect {
    MATCH_START,
    COUNTDOWN_TICK,
    BED_SLEEP,
    FOOTSTEP,
    UI_CLICK,
    UI_DENY,
    COIN,
    BUILD,
    UPGRADE,
    UPGRADE_MAX,
    TURRET_FIRE,
    TURRET_HEAVY_FIRE,
    FROST_FIRE,
    TESLA_ARC,
    GUILLOTINE_SLASH,
    MINE_BLAST,
    TALISMAN_CHARM,
    TRAP_NET,
    HOLY_HEAL,
    SHIELD_ACTIVATE,
    REPAIR,
    DOOR_SCRATCH,
    DOOR_BREAK,
    GHOST_ROAR,
    GHOST_RAGE,
    GHOST_SHOCK,
    GHOST_RETREAT,
    ALARM,
    SURVIVOR_ELIMINATED,
    VICTORY,
    DEFEAT,
    GHOST_ATTACK,
    GHOST_KILL_VOICE
}

enum class BgmTrack {
    NONE,
    LOBBY,
    BATTLE
}

interface SoundSink {
    var isMuted: Boolean
    var isSfxEnabled: Boolean
    var isBgmEnabled: Boolean
    var sfxVolume: Float
    var bgmVolume: Float

    fun play(effect: SoundEffect)
    fun playAt(effect: SoundEffect, worldX: Float, worldY: Float, intensity: Float = 1f) = play(effect)
    fun updateListener(worldX: Float, worldY: Float) = Unit
    fun setBgm(track: BgmTrack) = Unit
    fun setTension(level: Float) = Unit
    fun onAppPause() = Unit
    fun onAppResume() = Unit
}

object NoOpSoundSink : SoundSink {
    override var isMuted: Boolean = true
    override var isSfxEnabled: Boolean = false
    override var isBgmEnabled: Boolean = false
    override var sfxVolume: Float = 0f
    override var bgmVolume: Float = 0f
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

data class SpatialMix(
    val leftGain: Float,
    val rightGain: Float
) {
    val maxGain: Float get() = max(leftGain, rightGain)
}

/**
 * 纯 Kotlin 2D 空间立体声混音器（距离衰减 + 左右声道声像）：
 * - 近距离保持满音量，远距离平滑二次衰减；
 * - 支持事件级 `minFloorGain`（如破门、鬼吼在地图另一端仍清晰可闻且带方位感）。
 */
object SpatialAudioMixer {
    const val DEFAULT_NEAR_DIST = 3.5f
    const val DEFAULT_MAX_DIST = 18.0f
    const val PAN_SPAN_TILES = 10.0f
    const val MAX_PAN = 0.72f

    fun compute(
        sourceX: Float,
        sourceY: Float,
        listenerX: Float,
        listenerY: Float,
        falloff: Float = 1.0f,
        minFloorGain: Float = 0.0f,
        nearDist: Float = DEFAULT_NEAR_DIST,
        maxDist: Float = DEFAULT_MAX_DIST
    ): SpatialMix {
        if (falloff <= 0f) return SpatialMix(1f, 1f)
        val dx = sourceX - listenerX
        val dy = sourceY - listenerY
        val dist = hypot(dx, dy)

        val rawGain = when {
            dist <= nearDist -> 1f
            dist >= maxDist -> minFloorGain
            else -> {
                val t = ((dist - nearDist) / (maxDist - nearDist)).coerceIn(0f, 1f)
                val curve = (1f - t) * (1f - t)
                minFloorGain + (1f - minFloorGain) * curve
            }
        }
        val effectiveGain = (1f - falloff + falloff * rawGain).coerceIn(0f, 1f)
        if (effectiveGain <= 0.001f) return SpatialMix(0f, 0f)

        val pan = ((dx / PAN_SPAN_TILES) * falloff).coerceIn(-MAX_PAN, MAX_PAN)
        // Equal-power panning normalized so center (pan = 0) yields (1.0, 1.0)
        val angle = (pan + 1f) * (PI.toFloat() * 0.25f)
        val norm = 1.4142135f
        val left = (cos(angle) * norm * effectiveGain).coerceIn(0f, 1f)
        val right = (sin(angle) * norm * effectiveGain).coerceIn(0f, 1f)
        return SpatialMix(left, right)
    }
}

/**
 * 纯 Kotlin 动态恐怖危机度计算器（0.0 ~ 1.0），驱动午夜心跳叠层平滑淡入/淡出。
 */
object TensionCalculator {
    fun compute(state: GameState, watchedSurvivorId: Int? = null): Float {
        if (state.phase == GamePhase.VICTORY || state.phase == GamePhase.DEFEAT) return 0f
        if (state.phase == GamePhase.COUNTDOWN) {
            return if (state.countdownRemaining <= 3.5f) {
                ((3.5f - state.countdownRemaining) / 3.5f * 0.28f).coerceIn(0f, 0.28f)
            } else {
                0f
            }
        }

        val g = state.ghost
        if (g.state == GhostState.DEAD || g.state == GhostState.WAITING) return 0f

        if (state.isGhostPlayerMode) {
            val lowHealth = ((0.70f - g.hpRatio) / 0.70f).coerceIn(0f, 1f) * 0.62f
            val controlled = if (g.stunTimer > 0f || g.rootTimer > 0f || g.state == GhostState.STUNNED) 0.26f else 0f
            val fighting = if (g.state == GhostState.ATTACKING_DOOR || g.state == GhostState.ENTERING_ROOM) 0.22f else 0f
            val rage = if (g.isRaging) 0.14f else 0f
            val hit = if (g.hitFlashTimer > 0f) 0.12f else 0f
            val dawn = (1f - (state.survivalLimitSeconds - state.elapsedSeconds) / 45f).coerceIn(0f, 1f) * 0.42f
            return (lowHealth + controlled + fighting + rage + hit + dawn).coerceIn(0f, 1f)
        }

        val focusSurvivor = state.player()
            ?: watchedSurvivorId?.let { id -> state.survivors.firstOrNull { it.id == id } }
            ?: state.survivors.firstOrNull { it.isAlive }
            ?: return 0f

        if (!focusSurvivor.isAlive) return 0f

        // 暴露在走廊被猛鬼追杀：极高危机感
        if (!focusSurvivor.isSleeping) {
            val d = hypot(g.x - focusSurvivor.x, g.y - focusSurvivor.y)
            val chaseThreat = when {
                g.state == GhostState.CHASING_OUTSIDE -> 0.95f
                d < 8f -> (0.55f + (1f - d / 8f) * 0.40f)
                else -> 0.42f
            }
            return chaseThreat.coerceIn(0f, 1f)
        }

        val room = state.roomById(focusSurvivor.roomId) ?: return 0f
        val doorX = room.door.outsidePos.x + 0.5f
        val doorY = room.door.outsidePos.y + 0.5f
        val distToDoor = hypot(g.x - doorX, g.y - doorY)

        var tension = 0f

        // 1. 猛鬼逼近距离感（< 10 格开始心跳，贴门拉高）
        if (distToDoor < 10.5f && g.state != GhostState.RETREATING && g.state != GhostState.HEALING) {
            val prox = (1f - (distToDoor - 2.0f).coerceAtLeast(0f) / 8.5f).coerceIn(0f, 1f)
            tension = max(tension, prox * 0.62f)
        }

        // 2. 猛鬼正在攻打目标宿舍门或破门进入
        val targetingFocus = g.targetRoomId == room.id
        if (targetingFocus && g.state == GhostState.ATTACKING_DOOR) {
            tension = max(tension, 0.72f)
            if (room.door.hpRatio < 0.55f) {
                val lowDoorBoost = ((0.55f - room.door.hpRatio) / 0.55f) * 0.28f
                tension += lowDoorBoost
            }
        } else if (targetingFocus && g.state == GhostState.ENTERING_ROOM) {
            tension = 1.0f
        } else if (room.door.isBroken) {
            tension = max(tension, 0.88f)
        }

        // 3. 狂暴状态额外压迫
        if (g.isRaging && (targetingFocus || distToDoor < 9.5f)) {
            tension += 0.18f
        }

        return tension.coerceIn(0f, 1f)
    }
}

data class SoundSpec(
    val resIds: List<Int>,
    val volume: Float,
    val minIntervalMs: Long,
    val pitchJitter: Float,
    val priority: Int = 2,
    val spatialFalloff: Float = 0f,
    val minSpatialGain: Float = 0f,
    val ducksBgm: Boolean = false
)

/**
 * 完整 44.1kHz OGG 音频资源目录：
 * - 33 个独立语义事件，63 个单声道 SFX 变体
 * - 3 条 44.1kHz 立体声无缝循环 BGM / 危机心跳音轨
 */
object SoundCatalog {
    val bgmResIds: Map<BgmTrack, Int> = mapOf(
        BgmTrack.LOBBY to R.raw.bgm_lobby,
        BgmTrack.BATTLE to R.raw.bgm_battle
    )
    val dangerHeartbeatResId: Int = R.raw.bgm_danger_heartbeat

    val specs: Map<SoundEffect, SoundSpec> = mapOf(
        SoundEffect.MATCH_START to SoundSpec(
            resIds = listOf(R.raw.sfx_start_bell, R.raw.sfx_start_wind, R.raw.sfx_start_heartbeat),
            volume = 0.92f,
            minIntervalMs = 150L,
            pitchJitter = 0.0f,
            priority = 3,
            ducksBgm = true
        ),
        SoundEffect.COUNTDOWN_TICK to SoundSpec(
            resIds = listOf(R.raw.sfx_countdown_tick_1, R.raw.sfx_countdown_tick_2),
            volume = 0.65f,
            minIntervalMs = 120L,
            pitchJitter = 0.02f,
            priority = 2
        ),
        SoundEffect.BED_SLEEP to SoundSpec(
            resIds = listOf(R.raw.sfx_sleep_lock_1, R.raw.sfx_sleep_lock_2),
            volume = 0.80f,
            minIntervalMs = 120L,
            pitchJitter = 0.02f,
            priority = 2
        ),
        SoundEffect.FOOTSTEP to SoundSpec(
            resIds = listOf(
                R.raw.sfx_footstep_1,
                R.raw.sfx_footstep_2,
                R.raw.sfx_footstep_3,
                R.raw.sfx_footstep_4
            ),
            volume = 0.34f,
            minIntervalMs = 140L,
            pitchJitter = 0.07f,
            priority = 1,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.UI_CLICK to SoundSpec(
            resIds = listOf(R.raw.sfx_ui_click_1, R.raw.sfx_ui_click_2),
            volume = 0.56f,
            minIntervalMs = 55L,
            pitchJitter = 0.03f,
            priority = 1
        ),
        SoundEffect.UI_DENY to SoundSpec(
            resIds = listOf(R.raw.sfx_ui_deny),
            volume = 0.64f,
            minIntervalMs = 140L,
            pitchJitter = 0.02f,
            priority = 1
        ),
        SoundEffect.COIN to SoundSpec(
            resIds = listOf(R.raw.sfx_coin_1, R.raw.sfx_coin_2),
            volume = 0.64f,
            minIntervalMs = 160L,
            pitchJitter = 0.03f,
            priority = 1
        ),
        SoundEffect.BUILD to SoundSpec(
            resIds = listOf(R.raw.sfx_build_1, R.raw.sfx_build_2),
            volume = 0.78f,
            minIntervalMs = 110L,
            pitchJitter = 0.04f,
            priority = 2
        ),
        SoundEffect.UPGRADE to SoundSpec(
            resIds = listOf(R.raw.sfx_upgrade_1, R.raw.sfx_upgrade_2, R.raw.sfx_upgrade_3),
            volume = 0.84f,
            minIntervalMs = 85L,
            pitchJitter = 0.04f,
            priority = 2
        ),
        SoundEffect.UPGRADE_MAX to SoundSpec(
            resIds = listOf(R.raw.sfx_upgrade_max),
            volume = 0.90f,
            minIntervalMs = 120L,
            pitchJitter = 0.0f,
            priority = 3
        ),
        SoundEffect.TURRET_FIRE to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_turret_1, R.raw.sfx_attack_turret_2, R.raw.sfx_attack_turret_3),
            volume = 0.44f,
            minIntervalMs = 145L,
            pitchJitter = 0.05f,
            priority = 1,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.TURRET_HEAVY_FIRE to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_turret_heavy_1, R.raw.sfx_attack_turret_heavy_2),
            volume = 0.56f,
            minIntervalMs = 165L,
            pitchJitter = 0.04f,
            priority = 1,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.FROST_FIRE to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_frost_1, R.raw.sfx_attack_frost_2),
            volume = 0.54f,
            minIntervalMs = 190L,
            pitchJitter = 0.05f,
            priority = 1,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.TESLA_ARC to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_tesla_1, R.raw.sfx_attack_tesla_2),
            volume = 0.68f,
            minIntervalMs = 210L,
            pitchJitter = 0.05f,
            priority = 2,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.GUILLOTINE_SLASH to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_guillotine),
            volume = 0.88f,
            minIntervalMs = 240L,
            pitchJitter = 0.03f,
            priority = 3,
            spatialFalloff = 0.85f,
            minSpatialGain = 0.25f
        ),
        SoundEffect.MINE_BLAST to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_mine),
            volume = 0.90f,
            minIntervalMs = 220L,
            pitchJitter = 0.03f,
            priority = 3,
            spatialFalloff = 0.85f,
            minSpatialGain = 0.22f
        ),
        SoundEffect.TALISMAN_CHARM to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_talisman),
            volume = 0.84f,
            minIntervalMs = 200L,
            pitchJitter = 0.03f,
            priority = 2,
            spatialFalloff = 0.80f,
            minSpatialGain = 0.22f
        ),
        SoundEffect.TRAP_NET to SoundSpec(
            resIds = listOf(R.raw.sfx_attack_trap_net),
            volume = 0.80f,
            minIntervalMs = 200L,
            pitchJitter = 0.03f,
            priority = 2,
            spatialFalloff = 0.85f,
            minSpatialGain = 0.18f
        ),
        SoundEffect.HOLY_HEAL to SoundSpec(
            resIds = listOf(R.raw.sfx_holy_heal),
            volume = 0.78f,
            minIntervalMs = 220L,
            pitchJitter = 0.02f,
            priority = 2,
            spatialFalloff = 0.90f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.SHIELD_ACTIVATE to SoundSpec(
            resIds = listOf(R.raw.sfx_shield_activate),
            volume = 0.84f,
            minIntervalMs = 220L,
            pitchJitter = 0.02f,
            priority = 2,
            spatialFalloff = 0.85f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.REPAIR to SoundSpec(
            resIds = listOf(R.raw.sfx_repair_1, R.raw.sfx_repair_2),
            volume = 0.78f,
            minIntervalMs = 150L,
            pitchJitter = 0.03f,
            priority = 2,
            spatialFalloff = 0.80f,
            minSpatialGain = 0.0f
        ),
        SoundEffect.DOOR_SCRATCH to SoundSpec(
            resIds = listOf(R.raw.sfx_door_scratch_1, R.raw.sfx_door_scratch_2, R.raw.sfx_door_scratch_3),
            volume = 0.84f,
            minIntervalMs = 240L,
            pitchJitter = 0.05f,
            priority = 2,
            spatialFalloff = 1.0f,
            minSpatialGain = 0.16f
        ),
        SoundEffect.GHOST_ATTACK to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_attack_1, R.raw.sfx_ghost_attack_2, R.raw.sfx_ghost_attack_3),
            volume = 0.88f,
            minIntervalMs = 240L,
            pitchJitter = 0.06f,
            priority = 2,
            spatialFalloff = 0.85f,
            minSpatialGain = 0.22f
        ),
        SoundEffect.DOOR_BREAK to SoundSpec(
            resIds = listOf(R.raw.sfx_door_break_1, R.raw.sfx_door_break_2),
            volume = 0.96f,
            minIntervalMs = 150L,
            pitchJitter = 0.02f,
            priority = 3,
            spatialFalloff = 0.75f,
            minSpatialGain = 0.40f,
            ducksBgm = true
        ),
        SoundEffect.GHOST_ROAR to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_roar_1, R.raw.sfx_ghost_roar_2, R.raw.sfx_ghost_roar_3),
            volume = 0.95f,
            minIntervalMs = 180L,
            pitchJitter = 0.02f,
            priority = 3,
            spatialFalloff = 0.65f,
            minSpatialGain = 0.48f,
            ducksBgm = true
        ),
        SoundEffect.GHOST_RAGE to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_rage_1, R.raw.sfx_ghost_rage_2),
            volume = 0.92f,
            minIntervalMs = 180L,
            pitchJitter = 0.02f,
            priority = 3,
            spatialFalloff = 0.75f,
            minSpatialGain = 0.36f,
            ducksBgm = true
        ),
        SoundEffect.GHOST_SHOCK to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_shock_1, R.raw.sfx_ghost_shock_2),
            volume = 0.94f,
            minIntervalMs = 180L,
            pitchJitter = 0.02f,
            priority = 3,
            spatialFalloff = 0.75f,
            minSpatialGain = 0.36f,
            ducksBgm = true
        ),
        SoundEffect.GHOST_RETREAT to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_retreat),
            volume = 0.80f,
            minIntervalMs = 300L,
            pitchJitter = 0.02f,
            priority = 2,
            spatialFalloff = 0.80f,
            minSpatialGain = 0.28f
        ),
        SoundEffect.ALARM to SoundSpec(
            resIds = listOf(R.raw.sfx_alarm_1, R.raw.sfx_alarm_2),
            volume = 0.95f,
            minIntervalMs = 200L,
            pitchJitter = 0.0f,
            priority = 3,
            ducksBgm = true
        ),
        SoundEffect.SURVIVOR_ELIMINATED to SoundSpec(
            resIds = listOf(R.raw.sfx_eliminated_1, R.raw.sfx_eliminated_2),
            volume = 0.95f,
            minIntervalMs = 150L,
            pitchJitter = 0.0f,
            priority = 3,
            spatialFalloff = 0.60f,
            minSpatialGain = 0.45f,
            ducksBgm = true
        ),
        SoundEffect.GHOST_KILL_VOICE to SoundSpec(
            resIds = listOf(R.raw.sfx_ghost_kill_voice_1, R.raw.sfx_ghost_kill_voice_2),
            volume = 0.94f,
            minIntervalMs = 320L,
            pitchJitter = 0.03f,
            priority = 3,
            spatialFalloff = 0.70f,
            minSpatialGain = 0.42f,
            ducksBgm = true
        ),
        SoundEffect.VICTORY to SoundSpec(
            resIds = listOf(R.raw.sfx_victory),
            volume = 0.95f,
            minIntervalMs = 150L,
            pitchJitter = 0.0f,
            priority = 3,
            ducksBgm = true
        ),
        SoundEffect.DEFEAT to SoundSpec(
            resIds = listOf(R.raw.sfx_defeat),
            volume = 0.95f,
            minIntervalMs = 150L,
            pitchJitter = 0.0f,
            priority = 3,
            ducksBgm = true
        )
    )

    fun specFor(effect: SoundEffect): SoundSpec = specs.getValue(effect)
}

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
            mixScheduler?.scheduleAtFixedRate(
                { runCatching { tickBgmMixer() } },
                60L,
                60L,
                TimeUnit.MILLISECONDS
            )
        }
    }

    private fun initSoundPool(ctx: Context) {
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
