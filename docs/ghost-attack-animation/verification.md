# [ghost-attack-animation] 猛鬼攻击动作与配音 — 验收证据报告

- **基线提交**：`b66684c75e24033f8ca5cd50e402d7a4e696edcb`（`origin/main` · `v1.4.1`）
- **Spec 锁版 Blob**：`db4f7bc88a22edc1a545ae8f8f6643e1a4b2d7cc`（`docs/ghost-attack-animation/spec.md`）
- **本机归档批次**：`batch-01`（`game-mgss-e0704aff7d75/ghost-attack-animation/batch-01`）

---

## 1. 工程门禁与自动化测试

| 门禁 / 套件 | 命令 | 结果 | 说明 |
| --- | --- | --- | --- |
| 发布/音效脚本单测 | `python3 -m unittest discover -s scripts -p 'test_*.py' -v` | **PASS（6/6）** | 校验全部 66 个 44.1kHz OGG 资产（63 SFX + 3 BGM）、新增 5 条配音时长/确定性/RMS 与变体差异 |
| Android JVM 全量单测 | `./gradlew testDebugUnitTest --no-daemon` | **PASS（52/52）** | `GhostAttackAnimationAndVoiceTest` 11 项 + `HorrorAudioAndUpgradeTest` 8 项 + `GhostModeTest` 17 项 + `GameSimulationTest` 12 项 + `AppUpdaterTest` 4 项 |
| Android 静态检查 | `./gradlew lintDebug --no-daemon` | **PASS（0 Errors）** | 无错误级告警 |
| Debug APK 构建 | `./gradlew assembleDebug --no-daemon` | **PASS** | 成功产出 `app/build/outputs/apk/debug/app-debug.apk` |

---

## 2. 场景级 AC 验收明细

### AC-1：攻击动画生命周期与三段式位姿曲线（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostAttackAnimationAndVoiceTest.kt`（`poseUsesThreePhasesAndReturnsSmoothlyToNeutral`、`strongerAttacksLungeFartherAndDiagonalSweepRespectsTheLimit` 等）
- 验证点：
  - `GhostAttackAnimator.computePose()` 在蓄力（`0.00..0.22`）、爆发前扑挥爪（`0.22..0.62`，`useAttackSprite == true` 且 `slashGlowAlpha > 0f`）、回弹（`0.62..1.00`）三段间保持边界连续与零偏移收口。
  - 前扑位移严格受 `MAX_LUNGE_TILES = 0.36f` 上限约束且不改变鬼物理坐标；狂暴（`1.35f`）与击杀（`1.45f`）幅度显式大于普通攻门（`1.0f`）。
  - 眩晕、撤退、祭坛回血与死亡状态立即将 `attackAnimTimer` 清零。

### AC-2：全模式攻击动作、爪痕特效与空间配音联动（`L1 + L2`，`in_process`）
- 证据：`app/src/test/kotlin/com/mgss/haunteddorm/GhostAttackAnimationAndVoiceTest.kt`
- 验证点：
  - 经典人类模式 AI 鬼、AI 观战模式、猎梦者点门攻门、猎梦者推摇杆顶门攻门及破门淘汰舍友均正确触发 `attackAnimTimer`、翻转 `attackSwingSign`、生成 `VisualEffectType.GHOST_CLAW_SLASH`（普通暗红 `0xFFDC2626`、狂暴血红 `0xFFFF1744`、护盾青蓝 `0xFF22D3EE`），并调用 `soundSink.playAt` 播放 `SoundEffect.GHOST_ATTACK` 与 `SoundEffect.GHOST_KILL_VOICE`。
  - 既有 `GameSimulationTest`（12/12）、`GhostModeTest`（17/17）与 `AppUpdaterTest`（4/4）零改动全绿。

### AC-3：离线配音生成与音频目录升级闭环（`L1 + L2`，Python + JVM）
- 证据：`scripts/test_generate_horror_sfx.py`、`app/src/test/kotlin/com/mgss/haunteddorm/HorrorAudioAndUpgradeTest.kt`
- 验证点：
  - `scripts/generate-horror-sfx.py` 确定性生成 `sfx_ghost_attack_1..3.ogg`（3 变体，`0.32s..0.38s`）与 `sfx_ghost_kill_voice_1..2.ogg`（2 变体，`0.65s..0.80s`），原有 61 个 `.ogg` 资产零改动。
  - `SoundCatalog` 升级至 `33` 事件 / `63` 唯一 SFX 资源 ID / `3` BGM（经 Spec `AC-3` 显式替代原 `31/58` 计数断言）。

### AC-4：Android 工程构建与静态检查门禁
- 证据：`./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon`（`BUILD SUCCESSFUL`，52/52 测试通过、Lint 0 Errors、APK 构建成功）。

### AC-5：Android 模拟器实机视觉与运行态核验（`L3`，`target_container`）
- 运行载体：Android Emulator `medium_phone`（`emulator-5554`，`1080×2400`，包名 `com.mgss.haunteddorm.debug`）。
- 实测与日志校验：
  - 在观战/经典视角与猎梦者模式下均实测到猛鬼切换 `sprite_ghost_attack` 向前扑击并伴随门面三道猩红爪痕特效，HUD/摇杆/技能面板无重叠或裁切。
  - `adb -s emulator-5554 logcat -d` 零 `FATAL EXCEPTION`、零 `SoundPool` 加载报错。
- 视觉配对截图：
  1. 普通攻门挥爪：`docs/ghost-attack-animation/design/01_ghost_door_attack_normal.png` ⇄ `docs/ghost-attack-animation/actual/01_ghost_door_attack_normal_actual.png`
  2. 猎梦者攻门挥爪：`docs/ghost-attack-animation/design/02_ghost_door_attack_rage.png` ⇄ `docs/ghost-attack-animation/actual/02_ghost_door_attack_rage_actual.png`

---

## 3. 未验证边界与残余风险披露
- 模拟器采用 headless 模式运行，物理设备外放真实听感与混合音量听觉平衡需在真机安装后试听复核（音频采样率、峰值、RMS、2D 空间衰减曲线及 `SoundPool` 加载无报错均已通过自动化与 `logcat` 核验）。
- `02_ghost_door_attack_rage_actual.png` 实机截图捕获于猎梦者模式 Lv.1 攻门态，Lv.3 狂暴态更高强度动作与颜色差异已通过 `GhostAttackAnimationAndVoiceTest` L2 断言及 AI Lv.4 狂暴对局运行验证。
