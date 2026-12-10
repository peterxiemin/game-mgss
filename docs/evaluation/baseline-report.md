# 《猛鬼宿舍》功能 · 质量 · 性能 · 安全基线打标报告

- **基线版本**：`v1.1.0-baseline`
- **评估时间**：`2026-12-10T22:25:02+08:00`
- **Git 分支 / 提交**：`feat/evaluation-baseline-s-grade` @ `c132a7d`
- **综合评分**：**98.41 / 100**（等级 **`S`**）

## 1. 四维度总览

| 评估维度 | 权重 | 得分 | PASS | WARN | FAIL | SKIPPED |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 功能 (Functionality) | 30% | **100.0** | 6 | 0 | 0 | 0 |
| 质量 (Quality) | 25% | **100.0** | 6 | 0 | 0 | 0 |
| 性能 (Performance) | 25% | **93.64** | 10 | 0 | 1 | 0 |
| 安全 (Security) | 20% | **100.0** | 7 | 0 | 0 | 0 |

## 2. 四维度指标明细

### 2.1 功能 (Functionality) 指标明细

| 指标 ID | 指标名称 | 实测值 | 基线阈值 | 判定 |
| --- | --- | ---: | --- | --- |
| `unit_test_pass_rate` | Android JVM 单元测试通过率 | `100.0%` | PASS >= 100.0%, WARN >= 95.0% | **✅ PASS** |
| `script_test_pass_rate` | 工具脚本单元测试通过率 | `100.0%` | PASS >= 100.0%, WARN >= 95.0% | **✅ PASS** |
| `headless_sim_zero_error_rate` | 多策略无头推演零异常/零 NaN 率 | `100%` | PASS >= 100.0%, WARN >= 100.0% | **✅ PASS** |
| `classic_win_rate_pct` | 经典策略人类 AI 胜率 | `50%` | PASS [25.0, 80.0]%, WARN [10.0, 95.0]% | **✅ PASS** |
| `avg_match_duration_sec` | 无头对局平均时长 | `254.8153s` | PASS [60.0, 340.0]s, WARN [45.0, 360.0]s | **✅ PASS** |
| `strategy_differentiation_spread` | 可插拔策略差异分化度 | `100%` | PASS >= 5.0%, WARN >= 0.0001% | **✅ PASS** |

### 2.2 质量 (Quality) 指标明细

| 指标 ID | 指标名称 | 实测值 | 基线阈值 | 判定 |
| --- | --- | ---: | --- | --- |
| `lint_error_count` | Android Lint Error 数 | `0.0个` | PASS <= 0.0个, WARN <= 0.0个 | **✅ PASS** |
| `lint_warning_count` | Android Lint Warning 数 | `7.0个` | PASS <= 10.0个, WARN <= 30.0个 | **✅ PASS** |
| `core_engine_line_coverage_pct` | 核心游戏层 (game/) 行覆盖率 | `86.58%` | PASS >= 70.0%, WARN >= 50.0% | **✅ PASS** |
| `pure_layer_android_coupling` | 纯逻辑层 Android UI 耦合数 | `0.0处` | PASS <= 0.0处, WARN <= 0.0处 | **✅ PASS** |
| `max_kotlin_file_lines` | 单文件最大代码行数 | `980.0行` | PASS <= 1000.0行, WARN <= 1800.0行 | **✅ PASS** |
| `runtime_fatal_exceptions` | 运行时致命异常数 (logcat) | `0.0次` | PASS <= 0.0次, WARN <= 0.0次 | **✅ PASS** |

### 2.3 性能 (Performance) 指标明细

| 指标 ID | 指标名称 | 实测值 | 基线阈值 | 判定 |
| --- | --- | ---: | --- | --- |
| `engine_step_avg_ms` | GameEngine.step 平均耗时 | `0.0073ms` | PASS <= 0.5ms, WARN <= 1.5ms | **✅ PASS** |
| `engine_step_p99_ms` | GameEngine.step P99 耗时 | `0.0277ms` | PASS <= 2.0ms, WARN <= 5.0ms | **✅ PASS** |
| `pathfinder_avg_ms` | GridPathfinder 全图寻路平均耗时 | `0.0413ms` | PASS <= 0.3ms, WARN <= 1.0ms | **✅ PASS** |
| `pathfinder_p99_ms` | GridPathfinder 全图寻路 P99 耗时 | `0.1033ms` | PASS <= 1.0ms, WARN <= 3.0ms | **✅ PASS** |
| `debug_apk_size_mb` | Debug APK 包体积 | `16.68MB` | PASS <= 30.0MB, WARN <= 50.0MB | **✅ PASS** |
| `cold_start_ttid_ms` | 冷启动首帧时间 (TTID) | `1360.0ms` | PASS <= 1500.0ms, WARN <= 2500.0ms | **✅ PASS** |
| `gfx_frame_p95_ms` | 战斗态渲染帧耗时 P95 | `34.0ms` | PASS <= 16.67ms, WARN <= 33.33ms | **❌ FAIL** |
| `gfx_janky_pct` | 战斗态掉帧率 (Janky Frames) | `0.59%` | PASS <= 5.0%, WARN <= 15.0% | **✅ PASS** |
| `gfx_frozen_frames` | 战斗态冻结帧数 (>700ms) | `0.0帧` | PASS <= 0.0帧, WARN <= 2.0帧 | **✅ PASS** |
| `mem_total_pss_mb` | 战斗态内存 TOTAL PSS | `131.78MB` | PASS <= 250.0MB, WARN <= 400.0MB | **✅ PASS** |
| `mem_graphics_mb` | 战斗态 Graphics 显存/贴图占用 | `0.0MB` | PASS <= 120.0MB, WARN <= 200.0MB | **✅ PASS** |

### 2.4 安全 (Security) 指标明细

| 指标 ID | 指标名称 | 实测值 | 基线阈值 | 判定 |
| --- | --- | ---: | --- | --- |
| `secret_leak_count` | 敏感密钥与凭证泄露数 | `0.0处` | PASS <= 0.0处, WARN <= 0.0处 | **✅ PASS** |
| `insecure_network_and_tls_issues` | 不安全网络传输与 TLS 风险数 | `0.0处` | PASS <= 0.0处, WARN <= 0.0处 | **✅ PASS** |
| `apk_update_integrity_checks_pct` | 应用内更新 APK 完整性与来源校验率 | `100.0%` | PASS >= 100.0%, WARN >= 50.0% | **✅ PASS** |
| `manifest_security_hardening_issues` | AndroidManifest 安全加固缺陷数 | `0.0个` | PASS <= 0.0个, WARN <= 1.0个 | **✅ PASS** |
| `release_hardening_score_pct` | Release 构建加固达标率 | `100.0%` | PASS >= 100.0%, WARN >= 50.0% | **✅ PASS** |
| `lint_security_issues` | Android Lint Security 类问题数 | `0.0个` | PASS <= 0.0个, WARN <= 1.0个 | **✅ PASS** |
| `unsafe_api_usage_count` | 高危 API 与弱加密模式使用数 | `0.0处` | PASS <= 0.0处, WARN <= 1.0处 | **✅ PASS** |

## 3. 多策略无头对抗平衡性矩阵

| 舍友策略 | 猛鬼策略 | 规则政策 | 人类胜率 | 平均时长 | 猛鬼最高级 | 最高金币 |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| `classic` | `classic_ghost` | `classic_rules` | 50% | 331.5176s | Lv.10.5 | 17589 |
| `greedy` | `classic_ghost` | `classic_rules` | 100% | 303.187s | Lv.8.25 | 143310 |
| `fortress` | `classic_ghost` | `classic_rules` | 0% | 178.3563s | Lv.7 | 552 |
| `classic` | `weakest_hunter` | `classic_rules` | 100% | 293.3394s | Lv.6 | 9276 |
| `greedy` | `weakest_hunter` | `classic_rules` | 100% | 197.5324s | Lv.4.25 | 19457 |
| `fortress` | `weakest_hunter` | `classic_rules` | 0% | 224.9591s | Lv.8 | 916 |
| `classic` | `classic_ghost` | `turbo_rules` | 100% | 180.0064s | Lv.8 | 20476 |

## 4. 包体构成与架构质量透视

- **Debug APK 总大小**：`16.68 MB`（DEX `11.38 MB` · `drawable-nodpi` `3.51 MB` · `raw` 音效 `0.93 MB` · 其他 `0.56 MB`）
- **最大 Kotlin 文件 Top 3**：`DormRenderer.kt` (980 行)，`GameScreen.kt` (963 行)，`G1PreviewComponents.kt` (937 行)
- **核心层 `game/` 覆盖率**：行覆盖 `86.58%`（3110/3592），分支覆盖 `72.3%`
- **模拟器实测环境**：`emulator-5554`（medium_phone），冷启动样本 `[1973, 1360, 1294]` ms，渲染总帧 `854`（P50 `25.0ms` / P95 `34.0ms` / P99 `40.0ms`），内存 Java `16.45MB` / Native `40.95MB` / Graphics `0.0MB`

## 5. 安全审计透视 (Security Findings)

- 未检出安全配置风险或代码安全隐患。

## 6. 需关注与优先优化项（FAIL / WARN）

- **[FAIL] `gfx_frame_p95_ms` (战斗态渲染帧耗时 P95)**：实测 `34.0ms`，基线要求 `PASS <= 16.67ms, WARN <= 33.33ms`。
