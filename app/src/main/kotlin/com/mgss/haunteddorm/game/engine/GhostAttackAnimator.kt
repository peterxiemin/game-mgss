package com.mgss.haunteddorm.game.engine

import com.mgss.haunteddorm.game.model.GhostStateData
import kotlin.math.hypot
import kotlin.math.sin

data class GhostAttackPose(
    val offsetXTiles: Float = 0f,
    val offsetYTiles: Float = 0f,
    val forwardTiltDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val useAttackSprite: Boolean = false,
    val slashGlowAlpha: Float = 0f
)

object GhostAttackAnimator {
    const val NORMAL_DURATION_SEC = 0.34f
    const val RAGE_DURATION_SEC = 0.26f
    const val KILL_DURATION_SEC = 0.42f
    const val MAX_LUNGE_TILES = 0.36f

    private const val STRIKE_START = 0.22f
    private const val STRIKE_PEAK = 0.40f
    private const val RECOVERY_START = 0.62f
    private const val STRIKE_END_WEIGHT = 0.52f

    fun computePose(ghost: GhostStateData): GhostAttackPose {
        if (!ghost.isAttackAnimating) return GhostAttackPose()

        val dx = ghost.attackTargetX - ghost.x
        val dy = ghost.attackTargetY - ghost.y
        val distance = hypot(dx, dy)
        val dirX = if (distance < 1e-4f) {
            if (ghost.facingLeft) -1f else 1f
        } else {
            dx / distance
        }
        val dirY = if (distance < 1e-4f) 0f else dy / distance

        val amp = ghost.attackIntensity.coerceIn(0.85f, 1.75f)
        val p = ghost.attackAnimProgress
        if (p < STRIKE_START) {
            val pull = sin((p / STRIKE_START) * Math.PI).toFloat()
            val windup = pull * pull * amp
            return GhostAttackPose(
                offsetXTiles = -dirX * 0.09f * windup,
                offsetYTiles = -dirY * 0.09f * windup,
                forwardTiltDeg = -10f * windup,
                scaleX = 1f - 0.08f * windup,
                scaleY = 1f + 0.06f * windup
            )
        }

        val striking = p < RECOVERY_START
        val weight = when {
            p < STRIKE_PEAK -> smoothStep((p - STRIKE_START) / (STRIKE_PEAK - STRIKE_START))
            striking -> 1f - (1f - STRIKE_END_WEIGHT) *
                smoothStep((p - STRIKE_PEAK) / (RECOVERY_START - STRIKE_PEAK))
            else -> STRIKE_END_WEIGHT * (1f - smoothStep((p - RECOVERY_START) / (1f - RECOVERY_START)))
        }
        val strength = weight * amp
        val lunge = 0.24f * strength
        val sweep = 0.035f * strength * ghost.attackSwingSign
        val offsetX = dirX * lunge - dirY * sweep
        val offsetY = dirY * lunge + dirX * sweep
        val offsetLength = hypot(offsetX, offsetY)
        // Leave room for rounding when scaling the two components back to the limit.
        val limitScale = if (offsetLength > MAX_LUNGE_TILES) (MAX_LUNGE_TILES - 1e-6f) / offsetLength else 1f
        return GhostAttackPose(
            offsetXTiles = offsetX * limitScale,
            offsetYTiles = offsetY * limitScale,
            forwardTiltDeg = 17f * strength,
            scaleX = 1f + 0.12f * strength,
            scaleY = 1f - 0.09f * strength,
            useAttackSprite = striking,
            slashGlowAlpha = if (striking) 0.08f + 0.20f * strength else 0f
        )
    }

    private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)
}
