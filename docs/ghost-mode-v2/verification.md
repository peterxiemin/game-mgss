# [ghost-mode-v2] 猎梦者（猛鬼）玩家操控模式 — 验收证据报告

- **基线提交**：`7c10775779d8f781f7c708b612bdb52709ada49f`（`origin/main`）
- **Spec 锁版 Blob**：`16756e7c87a66b14b215331d653faffd2945a1d3`（`docs/ghost-mode-v2/spec.md`）
- **本机归档批次**：`batch-02`（`game-mgss-e0704aff7d75/ghost-mode-v2/batch-02`，含首轮盲审回修复测）

---

## 1. 工程门禁与自动化测试

| 门禁 / 套件 | 命令 | 结果 | 说明 |
| --- | --- | --- | --- |
| 发布/音效脚本单测 | `python3 -m unittest discover -s scripts -p 'test_*.py' -v` | **PASS（6/6）** | 含版本号递增与 61 个 44.1kHz OGG 音效校验 |
| Android JVM 全量单测 | `./gradlew testDebugUnitTest --no-daemon` | **PASS（37/37）** | 含既有 24 项回归测试（0 diff 未篡改）+ 新增 `GhostModeTest` 13 项 |
| Android 静态检查 | `./gradlew lintDebug --no-daemon` | **PASS（0 Errors）** | 无错误级告警 |
| Debug APK 构建 | `./gradlew assembleDebug --no-daemon` | **PASS** | 产出可安装 `app-debug.apk` |

---

## 2. 场景级 AC 验收明细

### AC-1：角色模式装配与向后兼容（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostModeTest.kt`（`rolePersistsWithSafeFallbackAndLegacyConfigsKeepTheirRoles`、`sixFairAiSurvivorsSleepAndFastForwardWhileGhostInputWaitsForMidnight`）+ 既有 `GameSimulationTest` / `HorrorAudioAndUpgradeTest` / `AppUpdaterTest` 全绿且零改动。
- 验证点：
  - `MetaProgressStore.selectedPlayerRole` 正确读写 `"selected_player_role"`，非法值与 `SPECTATOR` 安全回退 `SURVIVOR`。
  - `PlayerRole.GHOST` 下 6 名 AI 舍友均 `isPlayer == false`，不享受人类方 `MetaBonuses`（初始金币 20、标准门血、标准炮台伤害、标准科技电费）。
  - 既有 `MatchConfig()` 与 `MatchConfig(isSpectatorMode = true)` 行为完全兼容。

### AC-2：猛鬼玩家操控闭环（点门 + 摇杆 + 回祭坛）（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostModeTest.kt`（`commandPathsToDoorAndEliminatesAfterBreachingWithoutDroppingValidTarget`、`joystickTakesOverAndCollidesWithIntactDoorThenWalksThroughBrokenDoor`、`diagonalJoystickCannotSlipAcrossAnIntactDoorFrame`、`joystickInterceptsAnExposedSurvivorWithoutAutomaticallyChasing`、`retreatHealsAtAltarAndCommandsCanInterruptEitherStage`）。
- 验证点：
  - 点击有人宿舍/房门正确 BFS 寻路至 `door.outsidePos`、攻门涨 XP 并飘伤、破门入室淘汰舍友并清空房内建筑；点击空房/不可达门/无效 ID 返回 `false` 且保留原有路径。
  - 摇杆连续移动严格遵守 `GridPathfinder` 碰撞约束，正面/斜角均不可穿入未破门房间，破门后可步入；推动摇杆立即接管自动寻路并可截杀走廊暴露舍友。
  - 点击回祭坛进入 `RETREATING` 返回祭坛回血，撤退与回血阶段均可随时被点门或推摇杆中断。

### AC-3：主动技能解锁、冷却与黑科技反制闭环（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostModeTest.kt`（技能门槛/冷却、符咒弹射器打断眩晕 3s、诱捕器拦截撤退定身 2.5s、眩晕期间输入阻断）。
- 验证点：
  - `Lv.1–2` 释放狂暴、`Lv.1–4` 释放震撼返回 `false`、播放 `UI_DENY` 且不进入冷却。
  - 达标等级手动释放狂暴（攻速/攻击/移速加成）与震撼（6 格范围炮台瘫痪，干扰塔免疫）及冷却准确生效。
  - 攻打含就绪「符咒弹射器」房间时施法被打断并眩晕 3s；攻打含就绪「诱捕器」房间时触发撤退或推摇杆拉走被定身 2.5s；眩晕期间移动/点门/施法均被拦截。

### AC-4：镜像胜负判定、结算奖励与音频紧张度（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostModeTest.kt`（全灭 6 舍友判胜、战死/天亮判负、蜜獾币奖励公式、240s 无头对局零 NaN、`TensionCalculator` 猛鬼视角）。
- 验证点：
  - 淘汰全部 6 名舍友进入 `VICTORY` 并发放胜利奖励；猛鬼血量归零或天亮仍有幸存者进入 `DEFEAT` 并按淘汰数发放保底币。
  - 240s 无头猛鬼对局零异常无 NaN；`TensionCalculator` 在倒计时尾声、残血受击、被控、临近天亮场景均输出 `[0f, 1f]` 有效紧张度。

### AC-5：Android 模拟器真机运行态与四方视觉比对（`L3`，`target_container`）
- 运行载体：Android Emulator `T3_Pixel_API36`（`emulator-5554`，`1080×2400`，`480dpi` / `360dp` 窄屏严苛视口，包名 `com.mgss.haunteddorm.debug`）。
- 实测发现与闭环修复：
  1. 首轮实机测试检出 `GhostHudBar` 与 `GhostActionDock` 因未传递 `tick: Int` 导致 Compose Strong Skipping 跳过 HUD 刷新的真实运行态缺陷，已当场修复并实机复测确认血量、XP、倒计时、倍速与提示条均实时动态刷新。
  2. 同步修复了 360dp 窄屏下大厅角色徽章与右侧「AI 观战」重叠、底部策略条双行折行、HUD 猎物计数折行以及结算奖励条间距问题。
  3. 依据独立盲审首轮阻断项定点回修：上移大厅右侧悬浮栏消除「AI 观战」与角色选择栏遮挡、收紧结算弹窗边距与字号使「获得蜜獾币奖励」与「+10 蜜獾币」完整展示无截断，并补充破门后摇杆靠近床上舍友直接淘汰，随后重跑全量门禁与模拟器复测更新组 1、组 3 实测截图（零崩溃）。
- 实测日志校验：`adb logcat -d` 零 `FATAL EXCEPTION` / 零崩溃。
- 视觉配对截图：
  1. 大厅选中猎梦者：`docs/ghost-mode-v2/design/01_lobby_ghost_selected.png` ⇄ `docs/ghost-mode-v2/actual/01_lobby_ghost_selected_actual.png`（同时实测冷重启 `force-stop` 后角色选择持久保留）
  2. 实战 HUD 与攻门态：`docs/ghost-mode-v2/design/02_ghost_hud_hunt.png` ⇄ `docs/ghost-mode-v2/actual/02_ghost_hud_hunt_actual.png`（实测点门寻路虚线、目标门猩红锁定框、顶部动态血量/XP/倒计时、左下摇杆、右下四宫格与点击回祭坛按钮响应）
  3. 结算弹窗态：`docs/ghost-mode-v2/design/03_ghost_result_modal.png` ⇄ `docs/ghost-mode-v2/actual/03_ghost_result_modal_actual.png`

---

## 3. 未验证边界与残余风险披露
- 模拟器实测已完成猎梦者败北结算态弹窗渲染，未在模拟器上手动通关全灭 6 名 AI（胜利弹窗文案/奖励计算与全灭判胜已由 `GhostModeTest` L2 自动化测试完整覆盖，且复用同一 `MatchResultModalDialog` 组件）。
- 物理真机音频外放听感与不同机型刘海/折叠屏安全区需发布后真机抽检。
