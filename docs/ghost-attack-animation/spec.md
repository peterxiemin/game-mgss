# [ghost-attack-animation] 猛鬼攻击动作与配音 — 交付契约 (Spec)

- **任务来源**：`local_dir` · `peterxiemin/game-mgss`
- **风险分流**：`T3`（新增精灵视觉资产、引擎攻击动画契约与音频目录扩充）
- **G1 锁定决策**：D-1=A / D-2=A / D-3=A / D-4=A

---

## 1. 范围与不做什么 (Scope & Non-goals)

### 1.1 本期包含 (In Scope)
1. **猛鬼攻击姿态精灵资产 (`sprite_ghost_attack.png`)**：
   - 在 `app/src/main/res/drawable-nodpi/sprite_ghost_attack.png` 新增 `256×256 RGBA` 攻击挥爪姿态帧（基于 `sprite_ghost.png` 同源视觉风格与轮廓合成并经 G1 离线视觉核验），表现为身体前倾扑击、双爪向前挥出并带有凌厉红眸与爪尖血色残影。
2. **三段式程序化攻击动画与朝向自适应**：
   - 攻门（`performGhostDoorAttack`）与破门入室淘汰舍友（`eliminateSurvivor`）时触发猛鬼攻击动画状态，支持普通、狂暴、击杀三种强度节奏：
     - **蓄力段（进度 `0.00..0.22`）**：向目标反方向微幅后撤蓄力、后仰角与轻度压缩，仍显示常态 `sprite_ghost`。
     - **爆发前扑挥爪段（进度 `0.22..0.62`）**：切换为 `sprite_ghost_attack`，朝目标方向快速前扑（像素级视觉位移，不修改物理寻路坐标），叠加前倾旋转角、横向拉伸放大与左右交替挥击微调。
     - **收爪回弹段（进度 `0.62..1.00`）**：平滑回落到常态漂浮位置并恢复 `sprite_ghost`。
   - **狂暴与击杀差异化**：狂暴态攻击时长更短、前扑幅度与倾角更强（`0.26s`、`intensity = 1.35f`）；淘汰舍友触发高强度处决扑击（`0.42s`、`intensity = 1.45f`）；常规攻门默认 `0.34s`、`intensity = 1.00f`（受极速攻门间隔上限约束）。
   - **目标朝向与交替挥击**：根据攻击目标坐标与鬼当前位置自动更新朝向（`facingLeft`），并在连续攻击间翻转 `attackSwingSign`（`+1f` / `-1f`），避免单调重复。
3. **猩红爪痕特效 (`VisualEffectType.GHOST_CLAW_SLASH`)**：
   - 在受击门面或击杀位置生成三道斜向猩红爪痕特效：普通攻门为暗红爪痕，狂暴攻门为高亮血红大爪痕，门处于能量罩无敌护盾保护时为青蓝受阻火花爪痕。
4. **离线 DSP 合成恶鬼攻击与击杀配音（44.1kHz OGG）**：
   - 扩展 `scripts/generate-horror-sfx.py` 确定性生成 5 个 44.1kHz 单声道 OGG 配音变体落盘至 `app/src/main/res/raw/`：
     - `SoundEffect.GHOST_ATTACK`（3 变体：`sfx_ghost_attack_1.ogg` ~ `sfx_ghost_attack_3.ogg`）：多共振峰恶鬼低吼 + 挥爪破空撕裂声，空间立体声衰减（`spatialFalloff = 0.85f`、`minSpatialGain = 0.22f`），在攻门时与既有 `DOOR_SCRATCH` 联动播放。
     - `SoundEffect.GHOST_KILL_VOICE`（2 变体：`sfx_ghost_kill_voice_1.ogg` ~ `sfx_ghost_kill_voice_2.ogg`）：恶鬼噬魂低笑/尖啸，空间立体声 + BGM ducking（`spatialFalloff = 0.70f`、`minSpatialGain = 0.42f`、`ducksBgm = true`），在淘汰舍友时与既有 `SURVIVOR_ELIMINATED` 联动播放。
   - 接入既有 2D 空间立体声混音（`playAt`）、变体去重选择（`SoundVariantSelector`）以及音效静音/音量开关。
5. **全模式统一生效**：
   - 经典人类模式（AI 猛鬼）、AI 观战模式、猎梦者（玩家控鬼）模式（含点门攻门、推摇杆顶门自动攻门与破门击杀）均使用同一套攻击动作、爪痕特效与配音管线。

### 1.2 明确不做 (Non-goals)
- 不接入在线或设备端 TTS 真人/中文台词配音，也不引入第三方网络音频依赖。
- 不修改幸存者行走/躺平或炮台射击动画逻辑。
- 不在设置面板新增独立的“配音音量”滑杆（复用现有总静音与 SFX 音量控制）。
- 不调整猛鬼基础伤害、攻速间隔、门血量或局内外经济平衡数值。

---

## 2. 业务行为与异常降级 (Behavior & Fallback)

- **正常路径**：
  - 当 `performGhostDoorAttack(room, owner)` 触发时，引擎设置猛鬼攻击动画计时器与目标坐标（指向 `door.insidePos` 中心），翻转 `attackSwingSign`，同步生成 `GHOST_CLAW_SLASH` 特效，并按空间坐标依次播放 `DOOR_SCRATCH` 与 `GHOST_ATTACK`。
  - 当 `eliminateSurvivor(survivor, room)` 触发时，引擎设置高强度击杀扑击动画指向受害者/床位坐标，同步生成高亮 `GHOST_CLAW_SLASH` 特效，并按空间坐标播放 `GHOST_KILL_VOICE`。
  - `DormRenderer` 读取 `GhostAttackAnimator.computePose(...)` 计算纯视觉偏移（`offsetXTiles`、`offsetYTiles` 严格限定在合理范围，不超过 `0.36` 格）、倾斜角、缩放拉伸及攻击帧切换标志（`useAttackSprite`），保证物理碰撞坐标不被破坏。
- **异常与降级**：
  - **控制与状态中断**：猛鬼进入眩晕（`stunTimer > 0f` 或 `GhostState.STUNNED`）、撤退（`GhostState.RETREATING`）、祭坛回血（`GhostState.HEALING`）或死亡（`GhostState.DEAD`）时，立即清零 `attackAnimTimer = 0f`，防止带着前扑倾角退场或卡死在攻击帧。
  - **高频攻门与极速倍速**：单次攻击动画时长受当前有效攻门间隔上限约束（`min(baseDuration, effectiveInterval * 0.92f)`），确保狂暴或高倍速下不会出现动画重叠错乱；`SoundPool` 继续通过 `minIntervalMs`（`GHOST_ATTACK = 240ms`、`GHOST_KILL_VOICE = 320ms`）与并发上限节流防爆音。
  - **静音或无硬件音频环境**：关闭 SFX 或全局静音时音频静默且不阻塞主循环，攻击动作与爪痕特效仍正常呈现；JVM 单测可通过 `SoundSink`（含记录替身）完整观测调用时机与空间坐标。

---

## 3. 跨边界契约 (Contracts)

- **数据模型 (`app/src/main/kotlin/com/mgss/haunteddorm/game/model/`)**：
  - `GhostStateData` 新增字段（均带向后兼容默认值）：
    - `attackAnimTimer: Float = 0f`
    - `attackAnimDuration: Float = 0.34f`
    - `attackTargetX: Float = 0f`
    - `attackTargetY: Float = 0f`
    - `attackSwingSign: Float = 1f`
    - `attackIntensity: Float = 1f`
    - 派生属性：`isAttackAnimating: Boolean`、`attackAnimProgress: Float`（`0f..1f`）。
  - `VisualEffectType` 新增枚举值：`GHOST_CLAW_SLASH`。
- **纯 Kotlin 动画位姿契约 (`GhostAttackAnimator`)**：
  - 暴露纯函数 `computePose(ghost: GhostStateData): GhostAttackPose`（返回 `offsetXTiles`、`offsetYTiles`、`rotationDeg`、`scaleX`、`scaleY`、`useAttackSprite`），供 `DormRenderer` 实时渲染与 JVM 单元测试直接断言三段式动作曲线。
- **音频目录契约 (`SoundManager.kt`)**：
  - `SoundEffect` 新增 `GHOST_ATTACK` 与 `GHOST_KILL_VOICE`。
  - `SoundCatalog.specs` 总规模从 `31` 个事件 / `58` 个 SFX 变体升级为 **`33` 个事件 / `63` 个 SFX 变体**（3 条 BGM 保持不变）。
- **既有测试变更显式声明（Pactrail 历史保护对齐）**：
  - `AC-3` 明确取代 `app/src/test/kotlin/com/mgss/haunteddorm/HorrorAudioAndUpgradeTest.kt` 中既有 `soundCatalogCoversAll31Effects58SfxVariantsAnd3BgmTracks` 对旧数量（`31` 事件 / `58` 变体）的断言，以及 `scripts/test_generate_horror_sfx.py` 中预期 OGG 文件清单（由 `58` 个扩充至 `63` 个）；除上述经本契约明确扩展的目录计数与新增测试外，既有所有功能与回归测试断言保持零删改。

---

## 4. UI 视觉基线与场景级验收标准 (Visual Baseline & Acceptance Criteria)

### 4.1 视觉与交互依据（G1 离线高保真基线图）
- **核心新增精灵资产**：`app/src/main/res/drawable-nodpi/sprite_ghost_attack.png`（`256×256 RGBA`）
- **视口与安全区**：`411×891dp @ 420dpi`，竖屏安全区内 HUD、小地图、虚拟摇杆及右下角技能面板互不遮挡、无裁切。
- **离线高保真视觉基线图（已锁版落盘）**：
  1. 经典模式普通攻门挥爪基线：`docs/ghost-attack-animation/design/01_ghost_door_attack_normal.png`
  2. 猎梦者狂暴攻门挥爪与爪痕基线：`docs/ghost-attack-animation/design/02_ghost_door_attack_rage.png`

### 4.2 场景级验收标准 (Acceptance Criteria)

| 验收项 | 触发条件与可观察结果 | 必需层级、载体与环境 | 本期边界／后续验证 |
| --- | --- | --- | --- |
| **AC-1** | **攻击动画生命周期与三段式位姿曲线**：攻门（`performGhostDoorAttack`）与击杀（`eliminateSurvivor`）正确激活 `attackAnimTimer`、`attackTargetX/Y` 并交替翻转 `attackSwingSign`；`GhostAttackAnimator.computePose` 在蓄力（`0..0.22`）、爆发前扑挥爪（`0.22..0.62` 且 `useAttackSprite == true`）、回弹（`0.62..1.00`）输出连续平滑的位移/旋转/缩放曲线，狂暴与击杀幅度显式高于普通攻门；眩晕/撤退/回血/死亡时 `attackAnimTimer` 立即归零。 | `L1 + L2`（`in_process` JVM JUnit） | 本期闭环 |
| **AC-2** | **全模式攻击动作、爪痕特效与空间配音联动**：经典人类模式 AI 鬼攻门、猎梦者模式点门攻门、猎梦者推摇杆顶门攻门及破门淘汰舍友均生成 `VisualEffectType.GHOST_CLAW_SLASH`（含护盾免疫青蓝区分）并调用 `soundSink.playAt` 触发 `GHOST_ATTACK` / `GHOST_KILL_VOICE`；原有游戏规则、寻路、攻防平衡与既有 `GameSimulationTest` / `GhostModeTest` 零回归。 | `L1 + L2`（`in_process` 引擎入口驱动） | 本期闭环 |
| **AC-3** | **离线配音生成与音频目录升级闭环**：运行 `python3 scripts/generate-horror-sfx.py` 确定性生成包含 `sfx_ghost_attack_1..3.ogg` 与 `sfx_ghost_kill_voice_1..2.ogg` 在内的全部 63 个单声道 44.1kHz OGG SFX 与 3 个 BGM，`python3 -m unittest discover -s scripts -p 'test_*.py' -v` 全绿；`SoundCatalog` 完整覆盖 `33` 个 `SoundEffect`、`63` 个唯一 SFX 资源 ID 与 `3` 条 BGM，取代 `HorrorAudioAndUpgradeTest` 旧 `31/58` 计数断言并通过全部音频单测。 | `L1 + L2`（Python unittest + JVM JUnit） | 本期闭环 |
| **AC-4** | **Android 工程构建与静态检查门禁**：在包含新增精灵、OGG 音频、引擎与渲染改动的完整候选树上执行 `./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon`，单测、Lint 与 Debug APK 打包全绿零错误。 | 工程门禁（Gradle 本地构建与测试） | 本期闭环 |
| **AC-5** | **Android 模拟器实机视觉与运行态核验**：在 `medium_phone` Android 模拟器安装运行 Debug APK，实际触发猛鬼攻门挥爪动画与爪痕特效，采集普通/猎梦者攻门实测截图落盘至 `docs/ghost-attack-animation/actual/`，与 G1 `design/` 基线图进行四方视觉比对，且 `adb logcat` 零崩溃及 `SoundPool` 加载报错。 | `L3`（`target_container` Android 模拟器 `medium_phone`） | 本机模拟器可达，合前闭环 |

---

## 5. 已锁定决策记录 (Decisions & Assumptions)

1. **D-1 视觉方案（选项 A）**：采用攻击姿态新贴图 `sprite_ghost_attack.png` + 三段式前扑/倾斜程序化动画 + `GHOST_CLAW_SLASH` 门面猩红爪痕特效。因上游图像生成接口 `gemini-nano-banana-3` 连续两次返回 HTTP 503 容量不足，攻击贴图基于 `sprite_ghost.png` 通过高精度前扑形变与红眸/爪尖高光合成产出，并已在 G1 Compose Preview 基线图中完成视觉核验。
2. **D-2 配音方案（选项 A）**：扩展 `scripts/generate-horror-sfx.py` 离线 DSP 合成 44.1kHz OGG 恶鬼低吼挥爪（`GHOST_ATTACK` 3 变体）与击杀噬魂声（`GHOST_KILL_VOICE` 2 变体），零外部依赖且确定性可复现。
3. **D-3 生效范围（选项 A）**：全模式（人类模式 AI 鬼、AI 观战模式、猎梦者玩家操控鬼）统一启用。
4. **D-4 编码路由（选项 A）**：遵循 Pactrail 预设，业务编码阶段派发本机 `codex` CLI（`gpt-6.2-sol`，`effort=high`）执行，设计出图与最终独立盲审保留当前 Antigravity 宿主。
