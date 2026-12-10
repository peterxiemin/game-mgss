# AGENTS.md — 猛鬼宿舍 (`peterxiemin/game-mgss`) 开发与发布规范

本仓库所有 coding agent 在修改代码、提交 PR 或触发发版时，必须遵守以下流程。

## 1. 分支保护与合并规则

- `main` 分支已启用 GitHub Branch Protection：
  - **禁止直接 `git push origin main`**，所有改动必须通过 Pull Request 合入。
  - **禁止 force push 与删除 `main`**。
  - **必须通过 CI 检查**：`test-and-build`（来自 `.github/workflows/ci.yml`）通过后才允许合并；管理员同样受约束（`enforce_admins: true`）。
  - 仓库已开启 **Auto-Merge**（`allow_auto_merge: true`）与合并后自动删除源分支（`delete_branch_on_merge: true`），合入方式使用 **Squash Merge**。

## 1.5 并行开发与多 Agent 隔离规范 (`git worktree`)

- **严禁多个 Agent / 会话共享主目录同时切分支或暂存提交**：当主工作区目录（仓库根目录）有其他会话的未提交改动，或需要并行开展多个任务时，禁止在主目录执行 `git checkout` / `git add -A` / `git pull --rebase`。
- **并行任务必须使用独立 `git worktree`**：
  ```bash
  git fetch origin main
  git worktree add ../game-mgss-wt-<topic> -b <feat|fix|chore>/<topic> origin/main
  ```
  后续所有文件编辑、本地测试、`git commit` 与 `git push` 均在 `../game-mgss-wt-<topic>` 目录内完成，确保各任务的工作区与 `HEAD` 完全隔离。
- **落后分支更新**：当其他并行 PR 率先合入 `main` 导致当前 PR 落后时，执行：
  ```bash
  gh pr update-branch <PR_NUMBER> --repo peterxiemin/game-mgss
  ```
  待 `test-and-build` 重新跑绿后即会自动完成合并。
- **完成后清理 worktree**：
  ```bash
  git worktree remove ../game-mgss-wt-<topic>
  git fetch origin --prune
  ```

## 2. 版本号自动递增规则

- 版本计算脚本：[scripts/compute-next-version.py](scripts/compute-next-version.py)，基线配置：[version.properties](version.properties)。
- **Android `versionCode` 公式**：`major * 10000 + minor * 100 + patch`（例如 `1.0.0 -> 10000`，`1.0.1 -> 10001`，`1.1.0 -> 10100`，`2.0.0 -> 20000`），保证单调递增以支持覆盖安装。
- **Conventional Commits 自动判定规则**（统计上一版本 `v*` Tag 至 `HEAD` 的提交）：
  - 含 `BREAKING CHANGE` / `BREAKING-CHANGE` 或 `<type>!:` → **Major**（`X+1.0.0`）
  - 含 `feat:` / `feat(scope):` → **Minor**（`X.Y+1.0`）
  - 其他提交（`fix:`、`perf:`、`refactor:`、`chore:` 等）→ **Patch**（`X.Y.Z+1`）
- **自动触发条件**（`.github/workflows/release.yml`）：
  - 每当 PR 合入 `main`，且自上一个 `v*` Tag 以来 `app/`、`build.gradle.kts`、`settings.gradle.kts` 或 `gradle/` 有变更时，CI 自动计算下一版本号、以 `-PversionName` / `-PversionCode` 构建签名 APK 并发布新的 GitHub Release。
  - 若某次合入暂不需发版，可在 Squash 合并标题/提交信息中包含 `[skip release]`。
  - 如需手动指定递增粒度，可在 GitHub Actions 手动触发 `Release Android APK`（选择 `auto` / `patch` / `minor` / `major`）。

## 3. Agent 标准发布流程 (SOP)

1. **新建隔离 worktree 分支**（切勿直接在 `main` 提交，也不要在脏工作区切换分支）：
   ```bash
   git fetch origin main
   git worktree add ../game-mgss-wt-<topic> -b <feat|fix|chore>/<topic> origin/main
   cd ../game-mgss-wt-<topic>
   ```
2. **本地开发与必须通过的验证**：
   ```bash
   python3 scripts/security-check.py
   python3 -m unittest discover -s scripts -p 'test_*.py' -v
   ./gradlew testDebugUnitTest assembleDebug --no-daemon
   ```
3. **提交变更（使用 Conventional Commits，严禁提交密钥与个人敏感信息）**：
   - 检查 `git status`（及 `python3 scripts/security-check.py --staged`），确保 `keystore.properties`、`*.jks`、`local.properties`、`.env`、`*.apk` 以及个人本地路径、个人邮箱、Token/密钥未被暂存。
   - 推送分支并发起 PR：
     ```bash
     git push -u origin <branch>
     gh pr create --repo peterxiemin/game-mgss --base main --head <branch> --title "<type>: <summary>" --body-file - <<'EOF'
     ## Summary
     - ...

     ## Verification
     - `./gradlew testDebugUnitTest assembleDebug --no-daemon` passed
     EOF
     ```
4. **开启 Auto-Merge 并等待合并（并行 PR 落后时自动/手动刷新分支）**：
   ```bash
   gh pr merge <PR_NUMBER> --repo peterxiemin/game-mgss --auto --squash --delete-branch
   gh pr checks <PR_NUMBER> --repo peterxiemin/game-mgss --watch
   # 若期间有其他 PR 先合入 main 导致分支过期：
   # gh pr update-branch <PR_NUMBER> --repo peterxiemin/game-mgss
   ```
   合并完成后返回主目录并清理 worktree：
   ```bash
   git worktree remove ../game-mgss-wt-<topic>
   git fetch origin --prune
   ```
5. **确认自动发版与 App 内更新可用**：
   ```bash
   gh run list --repo peterxiemin/game-mgss --workflow release.yml --limit 3
   gh run watch <RUN_ID> --repo peterxiemin/game-mgss --exit-status
   curl -fsSL https://api.github.com/repos/peterxiemin/game-mgss/releases/latest
   ```

## 4. 签名与安全约束

- 正式签名密钥存放在仓库外部的本地安全路径（通过 gitignored 的 `keystore.properties` 或环境变量 `MGSS_KEYSTORE_PATH` 指定，禁止将本机绝对路径或密钥写入仓库），与 GitHub Actions Secrets（`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`）保持一致。
- **严禁更换或提交签名密钥**，否则已安装旧版的设备无法通过应用内更新直接覆盖安装。
