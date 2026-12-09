<p align="center">
  <img src="docs/assets/app_icon.png" alt="猛鬼宿舍 Haunted Dorm App Icon" width="144" />
</p>

# 猛鬼宿舍 (Haunted Dorm) Android 原生复刻版

基于 **Kotlin + Jetpack Compose + Canvas** 的原生 Android 复刻版，采用「核心引擎 / 数值配置 / 可插拔策略」三层解耦架构，便于后续自由迭代与对比游戏策略。

## 下载与安装 / 应用内更新

- **Releases 页面**：[GitHub Releases](https://github.com/peterxiemin/game-mgss/releases)
- 下载最新 `haunted-dorm-v*.apk`（可配合 `SHA256SUMS.txt` 校验）安装到 Android 8.0+ 设备即可。
- **应用内自动更新**：进入游戏大厅后点击标题下方的版本标签（如 `v1.0.0 · 检查更新`），App 会自动查询 `https://api.github.com/repos/peterxiemin/game-mgss/releases/latest`，支持一键下载 APK、实时显示进度并拉起系统安装器（需在系统提示时允许「安装未知应用」）。

## 核心特性

- **双游戏模式**：经典人类模式（1 玩家 + 5 AI 舍友 vs 1 猛鬼）与 AI 观战推演模式（支持倍速）。
- **16 间异形宿舍大地图**：多联骨牌格网构造 L 型、凹字型、T 型、狭长型等 16 间不规则宿舍，支持单指拖屏、双指缩放与小地图快捷跳转。
- **15 种经典建筑与黑科技**：床、门、炮台、游戏机、维修台、矿机，以及能量罩、冰箱、符咒弹射器、取款机、诱捕器、倒刺、断头台、瞭望台、粒子加速器。
- **可插拔策略架构**：核心代码位于 `app/src/main/kotlin/com/mgss/haunteddorm/game/`：
  - `engine/`：寻路、计时、战斗与状态模拟引擎
  - `config/`：地图模板、数值表、蜜獾商店与本地持久化
  - `strategy/`：舍友 AI、猛鬼 AI 与全局规则政策注册表

## 本地构建与 Release 签名

```bash
# 运行全部 JVM 单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```

如需本地构建正式签名 APK，可在仓库根目录创建 gitignored 的 `keystore.properties`（或通过环境变量 `MGSS_KEYSTORE_PATH`、`MGSS_KEYSTORE_PASSWORD`、`MGSS_KEY_ALIAS`、`MGSS_KEY_PASSWORD` 传入）：

```properties
storeFile=/path/to/release.jks
storePassword=your-store-password
keyAlias=mgss-release
keyPassword=your-key-password
```

然后执行：

```bash
./gradlew assembleRelease
```

## 分支保护、自动版本号与发布流程

- **分支保护**：`main` 分支要求通过 Pull Request 合并，且必须通过 `Android CI`（`test-and-build`）检查。
- **自动递增版本号**：每次合入 `main` 且涉及应用/构建改动时，[release.yml](.github/workflows/release.yml) 会调用 [scripts/compute-next-version.py](scripts/compute-next-version.py) 根据自上一个 `v*` Tag 以来的 Conventional Commits 自动递增 `versionName`（SemVer）与 `versionCode`（`major * 10000 + minor * 100 + patch`），构建统一签名的 APK 并发布到 GitHub Releases。
- **Agent 操作规范**：详见 [AGENTS.md](AGENTS.md) 与工作区技能 [.agents/skills/release-workflow/SKILL.md](.agents/skills/release-workflow/SKILL.md)。

