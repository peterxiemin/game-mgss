# [mgss-android-v1] 猛鬼宿舍 Android 100%复刻与可插拔策略底座 — 交付契约 (Spec)

- **任务来源**：`local_dir`（主仓根目录）
- **风险分流**：`T3`（0→1 原生 Android 新应用 + 用户界面交互 + 完整玩法与可插拔策略契约）

---

## 1. 背景、目标与范围 (Scope & Non-goals)

### 1.1 背景与目标
在 Android 平台 100% 复刻《猛鬼宿舍》（躺平发育）经典玩法，并将**核心模拟引擎**、**数值与地图配置**、**AI/规则策略**三层彻底解耦，使后续修改与对比人类舍友策略、猛鬼 AI 策略及数值/规则参数时仅需编辑独立配置与策略模块，无需改动底层寻路与渲染代码。

### 1.2 本期包含 (In Scope)
1. **双游戏模式**：
   - **经典人类模式**：1 名玩家 + 5 名 AI 舍友 vs 1 名猎梦者猛鬼。
   - **观战 AI 推演模式**：6 名 AI 舍友 vs 1 名猛鬼，自由观战与倍速测试策略对抗。
2. **经典 16 间异形宿舍大地图与自由移动视角**：
   - 采用多联骨牌（Polyomino）格网掩码构建 **16 间各具形状的宿舍**（非统一矩形），涵盖 L 型转角房、凹字型 / U 型三面火力纵深房、T 型 / 凸字房、大空间不规则 S 级房（20–26 格）、狭长条形房、角落紧凑房与黄金对开门交叉火力房，搭配贯通走廊与顶部中央猛鬼祭坛。
   - **大地图自由相机交互**：整张大地图（约 `38×48` 格）远大于手机单屏视口；支持**单指拖拽自由平移地图**（倒计时与防守期均可随时拖屏观察全图与队友）、**双指捏合缩放（`0.55x`–`1.8x`）**、**点击/拖动小地图瞬移视角**，以及右下角「回到房间」「追踪猛鬼」一键居中；小地图实时绘制真实异形房间轮廓与**白色当前视野框**。
3. **核心玩法与双轨经济**：
   - 30 秒开局倒计时选房与入睡关门（全员入睡自动快进至 3 秒）；虚拟摇杆移动 + 点击寻路选房 + 上床睡觉。
   - 双轨资源：金币（床、矿机、取款机产出）与电力（游戏机产出）。
   - 全部 **15 种经典建筑与黑科技**：
     - 基础与经济/防线：床（Lv1–12）、门（Lv1–12，每次升级回满血）、炮台（Lv1–12，全图跨房交叉火力）、游戏机（Lv1–6）、维修台（Lv1–4，单房最多 4 座）、矿机（Lv1–4，单房最多 4 座）。
     - 高科技/黑科技（单房每种最多 1 座）：能量罩、冰箱、符咒弹射器、取款机、诱捕器、倒刺、断头台、瞭望台、粒子加速器。
   - 玩家主动技能：**应急维修**（3 秒内恢复门 35% 最大生命值，冷却 45 秒）；支持空地建造、升级对比与 50% 返还出售。
4. **猛鬼（猎梦者）AI 与成长机制**：
   - Lv1–12 以战养战成长：每次挠门与破门积累经验升级，属性跃升并刷新全图警报。
   - 主动技能：**狂暴**（短时大幅提升攻速与攻击力，Lv2 解锁）与**震撼**（范围压制/干扰，Lv4 解锁），可被符咒弹射器打断并反控 3 秒。
   - 残血撤退至祭坛快速回血、诱捕器定身拦截、破门入室淘汰舍友与摧毁建筑。
5. **蜜獾商店与可插拔策略底座**：
   - 本地持久化（`SharedPreferences`）蜜獾币结算、战绩统计、角色外观选择及 4 项局外永久强化（初始资金、铁门强化、炮台调校、科技折扣）。
   - 大厅内可直接切换内置多套 `SurvivorStrategy`、`GhostStrategy` 与 `GameRulesPolicy` 预设，并支持 `1x / 2x / 3x` 倍速与程序化本地音效（含静音开关）。

### 1.3 明确不做 (Non-goals)
- 不包含联网对战、房间匹配、排行榜或任何后端服务调用。
- 不包含广告 SDK、视频激励或内购支付系统。
- 本期不包含玩家手动操控猎梦者（反串鬼）模式（留作二期扩展）。
- 不依赖运行时网络下载图片或音频资源包；离线精灵图与大厅插画由 Nano Banana 预生成并打包为 `app/src/main/res/drawable-nodpi/` 透明 RGBA PNG 资产，音效由程序化 PCM 音频生成。

---

## 2. 0→1 极简技术基线与分层架构

- **平台与框架**：原生 Android（Kotlin + Jetpack Compose + 60fps Canvas），AGP 9，`minSdk = 26`，`targetSdk = 36`，强制竖屏 (`portrait`)。
- **包结构与职责解耦**（包名 `com.mgss.haunteddorm`）：
  1. `game/model/`：纯数据类与枚举（`GameTypes.kt`、`GameEntities.kt`）。
  2. `game/config/`：**数值与地图入口**（`GameBalanceConfig.kt`、`DormMapTemplates.kt`、`HoneyBadgerShopConfig.kt`、`MetaProgressStore.kt`）——后续调数值、改地图只改此包。
  3. `game/strategy/`：**策略扩展入口**（`SurvivorStrategy.kt`、`GhostStrategy.kt`、`GameRulesPolicy.kt`、`StrategyRegistry.kt`）——后续修改或新增 AI 与规则策略只改此包并注册到 `StrategyRegistry`。
  4. `game/engine/`：纯逻辑固定步长引擎与寻路（`GridPathfinder.kt`、`GameEngine.kt`）+ 程序化音效（`SoundManager.kt`），不耦合 Android UI，支持纯 JVM 单元测试。
  5. `ui/`：相机控制（`CameraController.kt`）、Canvas 顶视角渲染器（`DormRenderer.kt`）、大厅/对局/商店/策略/结算 Compose 界面（`LobbyScreen.kt`、`GameScreen.kt`）及入口（`MainActivity.kt`）。
- **工程门禁命令**：
  - 单元测试：`./gradlew testDebugUnitTest`
  - 静态检查：`./gradlew lintDebug`
  - 构建产物：`./gradlew assembleDebug`

---

## 3. 业务行为、数值契约与异常降级 (Behavior & Fallback)

### 3.1 核心数值与建筑契约
1. **床（Lv1–12）**：产出从 `1/s` 逐级翻倍至 `2048/s`；升级费用从 Lv2 `25g` 逐级翻倍至 Lv12 `25600g + 1024e`；除 Lv2 外，升至 Lv`k` 需当前房间门达到 Lv`k-1`。
2. **门（Lv1–12）**：血量从 `120` 逐级翻倍至 `245760`；升级费用从 Lv2 `16g` 逐级翻倍至 Lv12 `16384g + 1024e`（Lv6 起需电力）；每次升级立即恢复至新等级满血。
3. **炮台（Lv1–12）**：伤害从 `4` 逐级翻倍至 `8192`，射程 `4.5`–`8.5` 格，攻速间隔 `0.90s`–`0.58s`；Lv5 起需房间内具备对应等级游戏机前置；任意存活房间炮台在射程内均可自动锁定并攻击猛鬼（跨房交叉火力）。
4. **游戏机（Lv1–6）**：造价/升级 `200g` → `6400g`，每秒产出 `1 / 2 / 4 / 8 / 16 / 32` 电力。
5. **维修台（Lv1–4）**：`64g` 起，每座每秒恢复门 `2% / 3% / 4% / 5%` 最大生命值（单房上限 4 座）。
6. **矿机（Lv1–4）**：铜矿→银矿→金矿→钻石矿，`128g` 起，每秒额外产出 `8 / 16 / 32 / 64` 金币（单房上限 4 座）。
7. **9 种黑科技（单房每种限 1 座，均消耗电力）**：
   - 能量罩 (`64e`)：门血量 `<30%` 触发 3 秒无敌护盾（25 秒冷却）。
   - 冰箱 (`32e`)：降低攻门猛鬼 25% 攻击速度。
   - 符咒弹射器 (`64e`)：打断猛鬼狂暴/震撼技能并定身眩晕 3 秒（20 秒冷却）。
   - 取款机 (`64e`)：本房炮台每次命中猛鬼额外偷取 `2^(turretLv-1)` 金币。
   - 诱捕器 (`30e`)：猛鬼血量低下撤退时定身 2.5 秒（18 秒冷却）。
   - 倒刺 (`50e`)：猛鬼攻门期间每秒受到 1% 最大生命值反伤。
   - 断头台 (`128e`)：猛鬼血量 `<20%` 且在房门范围时触发斩杀，扣除 10% 最大生命值（20 秒冷却）。
   - 瞭望台 (`48e`)：本房所有炮台射程 +30%。
   - 粒子加速器 (`256e`)：本房所有炮台攻速 +40%。
8. **猛鬼（Lv1–12）与胜负判定**：
   - Lv1 基础 `320 HP / 16 ATK`，逐级呈 ~1.85–2.0 倍成长至 Lv12；挠门累计经验自动升级并回复 30% 新上限生命值。
   - 猛鬼血量归零或人类存活满 360 秒（天亮）判人类胜利；经典模式玩家被淘汰（或观战模式 6 名舍友全部淘汰）判失败。

### 3.2 异常与边界降级
1. **倒计时超时未入睡**：倒计时归零若玩家仍未进房上床，猛鬼在祭坛刷新后直接锁定位移中的玩家追击并淘汰，保证流程不卡死。
2. **音频硬件/单测环境不可用**：`SoundManager` 初始化或播放捕获异常并静默降级为静音空操作，绝不阻塞游戏循环或抛出未捕获异常。
3. **寻路阻断或目标房间失效**：`GridPathfinder` 无路径时实体原地停驻并在下一决策周期重选可达目标房间，禁止无限重算或越界访问网格。
4. **并发/高频点击建造与升级**：扣减金币与电力在引擎状态更新前执行原子前置校验（余额、房间归属、建筑上限、门/游戏机前置等级），不足或条件不符时拒绝扣费并保持状态不变。
5. **切后台与暂停恢复**：单帧时间步长 `dt` 严格钳制在 `[0f, 0.05f]` 内，切后台或暂停恢复后不发生穿墙、瞬移或经济暴跳。

---

## 4. UI 视觉基线与跨边界契约 (Visual Baseline & Contracts)

### 4.1 视觉规范、离线基线图与关键状态
- **可编辑视觉 Token 源码**：`app/src/main/kotlin/com/mgss/haunteddorm/ui/design/DesignTokens.kt`
- **离线 Nano Banana 精灵资产目录**：`app/src/main/res/drawable-nodpi/`（共 17 张透明/高清 PNG 资产：`bg_lobby.png`、`ui_title_plaque.png`、`icon_honey_badger.png`、`icon_strategy.png`、`sprite_ghost.png`、`sprite_survivor.png`、`sprite_survivor_2.png`、`sprite_survivor_3.png`、`sprite_bed.png`、`sprite_door_wood.png`、`sprite_door_iron.png`、`sprite_turret.png`、`sprite_console.png`、`sprite_repair.png`、`sprite_mine.png`、`sprite_shield_tech.png`、`sprite_talisman_tech.png`）
- **暗夜色彩 Token**：背景 `#0F0D18`、走廊格 `#232133`、宿舍木地板 `#3A2D26`、混凝土墙 `#4B475C`、金币 `#FFD54F`、电力 `#40C4FF`、危险红 `#FF3B5C`、安全绿 `#4ADE80`；所有界面适配系统状态栏与导航栏安全区（`WindowInsets`）。
- **G1 离线视觉基线（Compose Preview 实测渲染）**：
  1. 大厅主界面：`docs/mgss-android-v1/design/01_lobby.png`（含血月宿舍主视觉、铁皮木匾标题、右侧蜜獾商店/策略配置/AI观战悬浮入口、中央角色聚光展示台与 4 位独立造型角色栏、3D 立体「开始躺平」按钮）。
  2. 对局倒计时选房态：`docs/mgss-android-v1/design/02_countdown_map.png`（顶部 HUD、虚拟摇杆、外延可平移异形宿舍大地图、异形小地图与白色视野框、上床睡觉按钮）。
  3. 宿舍建造与黑科技面板：`docs/mgss-android-v1/design/03_build_sheet.png`（选中空地高亮、基础设施/黑科技双 Tab 建造面板）。
  4. 猛鬼狂暴攻门战斗态：`docs/mgss-android-v1/design/04_ghost_battle.png`（跨房交叉火力弹道、门能量罩、红字警报横幅、应急维修/回房间/追踪猛鬼快捷按钮、危险边缘红光）。
  5. 对局结算弹窗态：`docs/mgss-android-v1/design/05_result_modal.png`（胜负标题、2×2 战绩卡片、蜜獾币奖励、返回大厅/再来一局按钮）。

### 4.2 策略扩展内部契约（`game/strategy/`）
- `SurvivorStrategy`：`chooseRoom(survivor, state): Int?` 与 `decideAction(survivor, room, state): SurvivorAction`。
- `GhostStrategy`：`chooseTargetRoom(ghost, state): Int?`、`shouldRetreat(ghost, state): Boolean`、`shouldResumeHunt(ghost, state): Boolean`、`decideSkill(ghost, targetRoom, state): GhostSkillType?`。
- `GameRulesPolicy`：收入计算、炮台 DPS 加成、猛鬼经验成长与胜负判定钩子。

---

## 5. 场景级验收标准与边界 (Acceptance Criteria)

| 验收项 | 触发条件与可观察结果 | 必需层级、载体与环境 | 本期边界／后续验证 |
| --- | --- | --- | --- |
| **AC-1** | **异形地图连通与数值表完整**：16 间宿舍包含至少 5 类不同几何形状（L 型 / 凹字 U 型 / T 型 / 狭长条形 / 大空间异形），外墙沿格子边界精确闭合、所有门外均为走廊格，从猛鬼出生点 BFS 可达全部 16 扇门；床/门/炮台/游戏机/维修台/矿机/猛鬼 1–12 级配置单调有效且无死锁。 | `L1`（`in_process` JVM JUnit） | 本期闭环 |
| **AC-2** | **倒计时选房与上床闭环**：玩家移动或点击寻路进入空房可上床关门；5 名 AI 舍友自动选房入睡；全员入睡倒计时自动快进至 3s；未上床超时猛鬼正确追击走廊玩家。 | `L1 + L2`（`in_process` 引擎入口驱动） | 本期闭环 |
| **AC-3** | **双轨经济与 15 种建筑契约**：床/矿机/游戏机每秒正确产金产电；门升级前置约束有效且升级即回满血；炮台实现跨房交叉火力；9 种黑科技（能量罩/冰箱/符咒/取款机/诱捕/倒刺/断头台/瞭望台/粒子加速器）正确生效并按冷却触发；出售返还 50%；资源不足拒绝扣费。 | `L1 + L2`（`in_process` 引擎入口驱动） | 本期闭环 |
| **AC-4** | **猛鬼成长、技能、撤退与胜负闭环**：挠门涨经验升级并强化属性；狂暴/震撼可释放且可被符咒打断；残血撤退至祭坛回血；破门入室淘汰舍友；击杀猛鬼或守满 360s 判胜、玩家淘汰判负；240s 无头 AI 对局零异常无 NaN。 | `L1 + L2`（`in_process` 引擎入口驱动） | 本期闭环 |
| **AC-5** | **策略插拔与蜜獾商店持久化**：切换 `Classic` / `GreedyEconomy` / `FortressDefense` 与 `ClassicGhost` / `WeakestFirstGhost` 切实改变对局行为；蜜獾商店购买永久强化后持久化并在新对局生效。 | `L1 + L2`（`in_process`，`MetaProgressStore` + `StrategyRegistry`） | 本期闭环 |
| **AC-6** | **Android 真机/模拟器运行态与视觉体验**：APK 安装至 Android 模拟器 `T3_Pixel_API36` 启动，验证大厅、选房、单指拖拽平移/缩放地图（实测滑动手势改变相机视口）、建造/升级弹窗、战斗与安全区排版无遮挡/乱码，运行期间零 `FATAL EXCEPTION` 崩溃，留存截图证据并做四方比对。 | `L3`（`target_container` Android 模拟器） | 若模拟器无法启动则降级标注 `pending_env` 并披露原因，否则合前闭环 |

---

## 6. 关键决策说明 (Decisions)

1. **首版模式边界**：首版完整落地「经典人类模式 + 观战 AI 推演模式 + 全部 15 种建筑/黑科技 + 蜜獾商店 + 策略配置切换」，将玩家手动操控猎梦者模式留作二期扩展。
2. **图形与音频方案**：采用 Jetpack Compose + 60fps Canvas 结合离线打包的 Nano Banana 2D 精灵贴图（`drawable-nodpi/` 透明 RGBA PNG）及 `AudioTrack`/`SoundPool` 程序化合成音效，零运行时外部资源下载依赖，兼顾高质量卡通恐怖美术表现与离线稳定性。
3. **执行与盲审角色安排**：按项目角色预检结果，因当前宿主不直接支持调度 Codex 模型，编码实现拟沿用当前 Antigravity 执行模型；独立盲审通过只读子会话消费 `pactrail review-pack`（含模拟器实测截图读图比对）完成。
