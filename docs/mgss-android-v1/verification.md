# [mgss-android-v1] 验收与取证记录 (Verification)

## 1. 工程门禁（构建、静态检查与单元测试）
- **基线提交**：`cad8be6bae56e78cec4b31c1b292245387e964f8`（工作区增量候选）
- **执行命令**：
  ```bash
  ./gradlew testDebugUnitTest lintDebug assembleDebug
  ```
- **实测结果**：
  - `testDebugUnitTest`：`8` 项全过（`0` 跳过、`0` 失败、`0` 错误，耗时 `0.203s`），报告见 `app/build/test-results/testDebugUnitTest/TEST-com.mgss.haunteddorm.GameSimulationTest.xml`。
  - `lintDebug`：通过，生成 `app/build/reports/lint-results-debug.html`。
  - `assembleDebug`：成功生成 `app/build/outputs/apk/debug/app-debug.apk`。

## 2. 分层验收证据 (AC-1 ~ AC-6)

| 验收项 | 层级与载体 | 测试入口与实测结果 | 证据文件 |
| --- | --- | --- | --- |
| **AC-1** | `L1` (`in_process`) | `ac1_mapHas16IrregularRoomsAndFullBfsConnectivity` & `ac1_balanceTablesAreStrictlyMonotonicAndValid`：16 间宿舍含 7 种几何形状（L/凹字U/T/狭长/Z/阶梯/折角），无重叠格，所有门外为走廊且从猛鬼祭坛 BFS 可达全部 16 扇门；12 级成长表严格单调。 | `app/src/test/kotlin/com/mgss/haunteddorm/GameSimulationTest.kt` |
| **AC-2** | `L1 + L2` (`in_process`) | `ac2_playerAndAiRoomSelectionAndFastForwardCountdown` & `ac2_unbeddedPlayerGetsChasedAndEliminatedAfterCountdown`：玩家寻路进房入睡、全员入睡倒计时快进至 3s、未上床超时猛鬼追击淘汰。 | `app/src/test/kotlin/com/mgss/haunteddorm/GameSimulationTest.kt` |
| **AC-3** | `L1 + L2` (`in_process`) | `ac3_economyDoorPrerequisitesCrossfireAndAllBlackTech`：产金/产电、升床门前置、升门回满血、50% 出售返还、C2 瞭望台+炮台+ATM 跨房交叉火力与偷金、9 种黑科技唯一建造及能量罩/倒刺/冰箱减速/粒子加速器/断头台触发。 | `app/src/test/kotlin/com/mgss/haunteddorm/GameSimulationTest.kt` |
| **AC-4** | `L1 + L2` (`in_process`) | `ac4_full240SecondHeadlessAiSimulationNoExceptionsOrNaN` & `ac4_talismanCancelsRageTrapNetRootsRetreatAndDoorBreakEliminates`：240s（4800 步）无头 AI 对局零异常无 NaN；室外追击入睡恢复巡逻、符咒打断狂暴并眩晕、诱捕器定身撤退与祭坛回血、破门入室淘汰、天亮判胜与蜜獾币结算。 | `app/src/test/kotlin/com/mgss/haunteddorm/GameSimulationTest.kt` |
| **AC-5** | `L1 + L2` (`in_process`) | `ac5_strategiesSwapAndMetaStorePersistsUpgrades`：切换 `greedy`/`weakest_hunter`/`turbo_rules` 生效，蜜獾商店永久强化持久化并加成新对局；相机 `panBy` / `zoomBy` 边界正确。 | `app/src/test/kotlin/com/mgss/haunteddorm/GameSimulationTest.kt` |
| **AC-6** | `L3` (`target_container`) | 在 `T3_Pixel_API36` (`emulator-5554`, API 36) 安装 `app-debug.apk` 并完成实机交互验收：大厅展示、点击「开始躺平」、单指滑动平移大地图（小地图白色视野框同步移动）、走入 `C3` 上床打开建造面板、3x AI 观战猛鬼攻门战斗态；`adb logcat -d -s AndroidRuntime:E` 零 `FATAL EXCEPTION`。 | `docs/mgss-android-v1/actual/01_lobby_actual.png`、`02_countdown_actual.png`、`02b_panned_actual.png`、`03_build_actual.png`、`04_battle_actual.png` |

## 3. L3 真机交互截图说明
- `docs/mgss-android-v1/actual/01_lobby_actual.png`：大厅血月背景、牌匾标题、右侧悬浮图标与 3D 开始按钮在安全区内排版清晰。
- `docs/mgss-android-v1/actual/02_countdown_actual.png` & `02b_panned_actual.png`：实测 `input swipe 750 1100 200 720 450` 单指平移地图后，视口成功平滑移动至右侧 `D3/C4/D4` 区域，且小地图白色视野框实时同步，底部提示条无遮挡。
- `docs/mgss-android-v1/actual/03_build_actual.png`：最新包重装实测走入 `C3` 狭长房并「上床睡觉 (C3)」，全员入睡倒计时快进至 3s 后进入正式战斗，点击室内空地弹出双 Tab 建造面板，2 行建筑描述无截断或重叠，顶部与小地图实时同步战斗画面。
- `docs/mgss-android-v1/actual/04_battle_actual.png`：3x AI 推演观战模式下，Lv.2 猛鬼破除 `C2` 并游走攻击其他异形宿舍，双行 HUD 与「追踪猛鬼中」按钮对比度与单行排版正常。

## 4. 未直接复现的边界披露
- `ResultModalVisualPreview`（对局胜负结算弹窗）的 UI 样式在 G1 Compose Preview 基线与单测胜负逻辑（`AC-4`）中分别验证通过，未在模拟器上耗时等待完整 360 秒至自然结束。
- `SoundManager` 音频播放已在代码层捕获硬件异常并降级，真机实听效果需人工打开模拟器声音进一步主观体验。
