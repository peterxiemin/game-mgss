---
name: release-workflow
description: >-
  Follow the protected-main PR, automatic SemVer/versionCode bump, and GitHub
  Releases APK publishing workflow for peterxiemin/game-mgss. Use when creating
  PRs, merging changes to main, or triggering and verifying a new Android release.
---

# Release Workflow for `peterxiemin/game-mgss`

Always follow the rules in `AGENTS.md` at the repository root.

## Checklist

1. **Isolate in a `git worktree` from `origin/main`**:
   - Never commit or push directly to `main` (Branch Protection enforces PR + `test-and-build`).
   - Whenever parallel tasks run or the main working tree has uncommitted changes, NEVER switch branches or stage inside the shared workspace. Create an isolated worktree instead:
     `git fetch origin main && git worktree add ../game-mgss-wt-<topic> -b <type>/<topic> origin/main`
   - Use Conventional Commit prefixes (`feat:`, `fix:`, `chore:`, `feat!:`) because `.github/workflows/release.yml` determines the next SemVer (`patch` / `minor` / `major`) and `versionCode = major * 10000 + minor * 100 + patch` from commits since the latest `v*` tag.
2. **Pre-PR Verification**:
   - Run `python3 scripts/security-check.py`
   - Run `python3 -m unittest discover -s scripts -p 'test_*.py' -v`
   - Run `./gradlew testDebugUnitTest assembleDebug --no-daemon`
   - Verify `git diff --cached --name-only` (and `python3 scripts/security-check.py --staged`) contains no secrets, personal paths, personal emails, or sensitive files (`keystore.properties`, `*.jks`, `local.properties`, `.env`, `*.apk`).
3. **PR & Auto-Merge**:
   - Push branch and open PR with `gh pr create --repo peterxiemin/game-mgss --base main ... --body-file -` (use a single-quoted heredoc so backticks/`->` are not shell-interpreted).
   - Enable Auto-Merge immediately: `gh pr merge <PR_NUM> --repo peterxiemin/game-mgss --auto --squash --delete-branch` (or `gh pr merge <PR_NUM> --repo peterxiemin/game-mgss --squash --delete-branch` if CI already passed).
   - Watch checks: `gh pr checks <PR_NUM> --repo peterxiemin/game-mgss --watch`.
   - If another parallel PR landed first and `main` moved ahead (`strict: true`), run `gh pr update-branch <PR_NUM> --repo peterxiemin/game-mgss` so Auto-Merge completes once CI re-passes.
   - Include `[skip release]` in the squash commit message only when a release should be skipped explicitly.
4. **Cleanup & Verify Auto-Release**:
   - Remove the temporary worktree after merge: `git worktree remove ../game-mgss-wt-<topic> && git fetch origin --prune`.
   - Watch the `Release Android APK` run triggered on `main` (when `app/` or build files changed):
     `gh run list --repo peterxiemin/game-mgss --workflow release.yml --limit 3`
     `gh run watch <RUN_ID> --repo peterxiemin/game-mgss --exit-status`
   - Confirm `https://api.github.com/repos/peterxiemin/game-mgss/releases/latest` exposes the new `v*` tag and `haunted-dorm-v*.apk` asset.
