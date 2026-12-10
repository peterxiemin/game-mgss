package com.mgss.haunteddorm

import com.mgss.haunteddorm.game.engine.GameEngine
import com.mgss.haunteddorm.game.engine.GridPathfinder
import com.mgss.haunteddorm.game.model.GamePhase
import com.mgss.haunteddorm.game.model.GridPos
import com.mgss.haunteddorm.game.model.MatchConfig
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.random.Random

/**
 * 功能平衡性与引擎微基准评估测试。
 * 产出机器可读的 JSON 报告到 build/reports/evaluation/，供 scripts/evaluate_baseline.py 进行基线打标。
 */
class EvaluationBaselineTest {

    private fun evalOutputDir(): File {
        val custom = System.getProperty("mgss.eval.dir")?.takeIf { it.isNotBlank() }
        val dir = if (custom != null) File(custom) else File("build/reports/evaluation")
        dir.mkdirs()
        return dir
    }

    private fun percentile(sortedMs: List<Double>, p: Double): Double {
        if (sortedMs.isEmpty()) return 0.0
        val idx = (ceil((p / 100.0) * sortedMs.size).toInt() - 1).coerceIn(0, sortedMs.lastIndex)
        return sortedMs[idx]
    }

    private fun round4(v: Double): Double = String.format(Locale.US, "%.4f", v).toDouble()

    @Test
    fun benchmarkEngineStepAndPathfindingAndExportMetrics() {
        // 1. GridPathfinder 全图 BFS 寻路微基准
        val pathEngine = GameEngine(MatchConfig(isSpectatorMode = true), random = Random(1234))
        val pairs = mutableListOf<Pair<GridPos, GridPos>>()
        for (room in pathEngine.state.rooms) {
            pairs.add(pathEngine.state.ghostSpawnPos to room.door.outsidePos)
        }
        val rooms = pathEngine.state.rooms
        for (i in rooms.indices) {
            val next = rooms[(i + 5) % rooms.size]
            pairs.add(rooms[i].door.outsidePos to next.door.outsidePos)
        }

        // JIT 预热
        repeat(200) { i ->
            val pair = pairs[i % pairs.size]
            GridPathfinder.findPath(pathEngine.state, pair.first, pair.second)
        }

        val pathSamplesMs = ArrayList<Double>(1000)
        repeat(1000) { i ->
            val pair = pairs[i % pairs.size]
            val t0 = System.nanoTime()
            val path = GridPathfinder.findPath(pathEngine.state, pair.first, pair.second)
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            assertTrue("Expected valid path for $pair", path.isNotEmpty())
            pathSamplesMs.add(dtMs)
        }
        val sortedPath = pathSamplesMs.sorted()

        // 2. GameEngine.step(0.05f) 满编战斗态核心步长微基准
        val stepEngine = GameEngine(MatchConfig(isSpectatorMode = true), random = Random(2026))
        // 先推进 60s（1200 步）使全部 AI 入睡、建造防线并进入激烈战斗态
        repeat(1200) { stepEngine.step(0.05f) }
        // JIT 预热
        repeat(300) { stepEngine.step(0.05f) }

        val stepSamplesMs = ArrayList<Double>(4000)
        repeat(4000) {
            val t0 = System.nanoTime()
            stepEngine.step(0.05f)
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            stepSamplesMs.add(dtMs)
        }
        val sortedStep = stepSamplesMs.sorted()

        val pathAvg = pathSamplesMs.average()
        val pathP99 = percentile(sortedPath, 99.0)
        val stepAvg = stepSamplesMs.average()
        val stepP99 = percentile(sortedStep, 99.0)

        val payload = JSONObject().apply {
            put("pathfinder_samples", pathSamplesMs.size)
            put("pathfinder_avg_ms", round4(pathAvg))
            put("pathfinder_p50_ms", round4(percentile(sortedPath, 50.0)))
            put("pathfinder_p95_ms", round4(percentile(sortedPath, 95.0)))
            put("pathfinder_p99_ms", round4(pathP99))
            put("engine_step_samples", stepSamplesMs.size)
            put("engine_step_avg_ms", round4(stepAvg))
            put("engine_step_p50_ms", round4(percentile(sortedStep, 50.0)))
            put("engine_step_p95_ms", round4(percentile(sortedStep, 95.0)))
            put("engine_step_p99_ms", round4(stepP99))
        }
        File(evalOutputDir(), "perf_metrics.json").writeText(payload.toString(2))

        // 仅做严重退化兜底断言，精细分级由 baseline.json 打标脚本完成
        assertTrue("Pathfinder avg too slow: $pathAvg ms", pathAvg < 10.0)
        assertTrue("Engine step avg too slow: $stepAvg ms", stepAvg < 15.0)
    }

    private data class SimCombo(
        val survivorStrategyId: String,
        val ghostStrategyId: String,
        val rulesPolicyId: String,
        val seeds: List<Int>
    )

    private data class SimOutcome(
        val victory: Boolean,
        val defeat: Boolean,
        val durationSec: Float,
        val ghostMaxLevel: Int,
        val maxGoldEarned: Double,
        val aliveSurvivors: Int,
        val nanOrError: Boolean
    )

    @Test
    fun evaluateMultiStrategyBalanceAndExportMetrics() {
        val combos = listOf(
            SimCombo("classic", "classic_ghost", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("greedy", "classic_ghost", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("fortress", "classic_ghost", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("classic", "weakest_hunter", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("greedy", "weakest_hunter", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("fortress", "weakest_hunter", "classic_rules", listOf(101, 202, 303, 404)),
            SimCombo("classic", "classic_ghost", "turbo_rules", listOf(101, 202, 303, 404))
        )

        var totalMatches = 0
        var zeroErrorMatches = 0
        val classicResults = mutableListOf<SimOutcome>()
        val classicRulesDurations = mutableListOf<Double>()
        val comboSummaries = JSONArray()

        val winRatesByCombo = mutableListOf<Double>()
        val avgGoldByCombo = mutableListOf<Double>()

        for (combo in combos) {
            val outcomes = mutableListOf<SimOutcome>()
            for (seed in combo.seeds) {
                totalMatches++
                var hasError = false
                var finalOutcome: SimOutcome? = null
                try {
                    val engine = GameEngine(
                        config = MatchConfig(
                            isSpectatorMode = true,
                            survivorStrategyId = combo.survivorStrategyId,
                            ghostStrategyId = combo.ghostStrategyId,
                            rulesPolicyId = combo.rulesPolicyId
                        ),
                        random = Random(seed)
                    )
                    val maxSteps = ((engine.state.survivalLimitSeconds + 45f) / 0.05f).toInt()
                    var steps = 0
                    while (steps < maxSteps &&
                        engine.state.phase != GamePhase.VICTORY &&
                        engine.state.phase != GamePhase.DEFEAT
                    ) {
                        engine.step(0.05f)
                        steps++
                        val g = engine.state.ghost
                        if (g.x.isNaN() || g.y.isNaN() || g.hp.isNaN() ||
                            engine.state.survivors.any { it.x.isNaN() || it.y.isNaN() || it.coins.isNaN() }
                        ) {
                            hasError = true
                            break
                        }
                    }
                    finalOutcome = SimOutcome(
                        victory = engine.state.phase == GamePhase.VICTORY,
                        defeat = engine.state.phase == GamePhase.DEFEAT,
                        durationSec = engine.state.elapsedSeconds,
                        ghostMaxLevel = engine.state.ghost.maxLevelReached,
                        maxGoldEarned = engine.state.survivors.maxOf { it.totalGoldEarned },
                        aliveSurvivors = engine.state.survivors.count { it.isAlive },
                        nanOrError = hasError
                    )
                } catch (_: Throwable) {
                    hasError = true
                    finalOutcome = SimOutcome(
                        victory = false,
                        defeat = false,
                        durationSec = 0f,
                        ghostMaxLevel = 1,
                        maxGoldEarned = 0.0,
                        aliveSurvivors = 0,
                        nanOrError = true
                    )
                }

                if (!finalOutcome.nanOrError) {
                    zeroErrorMatches++
                }
                outcomes.add(finalOutcome)
                if (combo.rulesPolicyId == "classic_rules") {
                    classicRulesDurations.add(finalOutcome.durationSec.toDouble())
                }
                if (combo.survivorStrategyId == "classic" &&
                    combo.ghostStrategyId == "classic_ghost" &&
                    combo.rulesPolicyId == "classic_rules"
                ) {
                    classicResults.add(finalOutcome)
                }
            }

            val winRatePct = outcomes.count { it.victory } * 100.0 / outcomes.size
            val avgDuration = outcomes.map { it.durationSec.toDouble() }.average()
            val avgGhostLv = outcomes.map { it.ghostMaxLevel.toDouble() }.average()
            val avgMaxGold = outcomes.map { it.maxGoldEarned }.average()
            val avgAlive = outcomes.map { it.aliveSurvivors.toDouble() }.average()

            if (combo.rulesPolicyId == "classic_rules") {
                winRatesByCombo.add(winRatePct)
                avgGoldByCombo.add(avgMaxGold)
            }

            comboSummaries.put(
                JSONObject().apply {
                    put("survivor_strategy", combo.survivorStrategyId)
                    put("ghost_strategy", combo.ghostStrategyId)
                    put("rules_policy", combo.rulesPolicyId)
                    put("matches", outcomes.size)
                    put("win_rate_pct", round4(winRatePct))
                    put("avg_duration_sec", round4(avgDuration))
                    put("avg_ghost_max_level", round4(avgGhostLv))
                    put("avg_max_gold_earned", round4(avgMaxGold))
                    put("avg_alive_survivors", round4(avgAlive))
                    put("error_count", outcomes.count { it.nanOrError })
                }
            )
        }

        val zeroErrorRatePct = zeroErrorMatches * 100.0 / totalMatches
        val classicWinRatePct = classicResults.count { it.victory } * 100.0 / classicResults.size
        val avgClassicDuration = classicRulesDurations.average()

        val winSpread = (winRatesByCombo.maxOrNull() ?: 0.0) - (winRatesByCombo.minOrNull() ?: 0.0)
        val goldMax = avgGoldByCombo.maxOrNull() ?: 1.0
        val goldMin = avgGoldByCombo.minOrNull() ?: 0.0
        val goldSpreadPct = if (goldMax > 0.0) abs(goldMax - goldMin) * 100.0 / goldMax else 0.0
        val differentiationSpread = maxOf(winSpread, goldSpreadPct)

        val payload = JSONObject().apply {
            put("total_matches", totalMatches)
            put("zero_error_matches", zeroErrorMatches)
            put("headless_sim_zero_error_rate", round4(zeroErrorRatePct))
            put("classic_win_rate_pct", round4(classicWinRatePct))
            put("avg_match_duration_sec", round4(avgClassicDuration))
            put("strategy_win_rate_spread_pct", round4(winSpread))
            put("strategy_gold_spread_pct", round4(goldSpreadPct))
            put("strategy_differentiation_spread", round4(differentiationSpread))
            put("combos", comboSummaries)
        }
        File(evalOutputDir(), "balance_metrics.json").writeText(payload.toString(2))

        assertEquals("All headless matches must run without exceptions or NaN", totalMatches, zeroErrorMatches)
        assertTrue("Expected positive match durations", avgClassicDuration > 0.0)
    }
}
