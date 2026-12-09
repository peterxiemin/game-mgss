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

1. **Branch from `main`**:
   - Never commit or push directly to `main` (Branch Protection enforces PR + `test-and-build`).
   - Use Conventional Commit prefixes (`feat:`, `fix:`, `chore:`, `feat!:`) because `.github/workflows/release.yml` determines the next SemVer (`patch` / `minor` / `major`) and `versionCode = major * 10000 + minor * 100 + patch` from commits since the latest `v*` tag.
2. **Pre-PR Verification**:
   - Run `python3 -m unittest discover -s scripts -p 'test_*.py' -v`
   - Run `./gradlew testDebugUnitTest assembleDebug --no-daemon`
   - Verify `git diff --cached --name-only` contains no secrets (`keystore.properties`, `*.jks`, `local.properties`, `*.apk`).
3. **PR & Merge**:
   - Push branch and open PR with `gh pr create --repo peterxiemin/game-mgss --base main ... --body-file -` (use a single-quoted heredoc so backticks/`->` are not shell-interpreted).
   - Wait for `test-and-build`: `gh pr checks <PR_NUM> --repo peterxiemin/game-mgss --watch`.
   - Squash merge: `gh pr merge <PR_NUM> --repo peterxiemin/game-mgss --squash --delete-branch`.
   - Include `[skip release]` in the squash commit message only when a release should be skipped explicitly.
4. **Verify Auto-Release & In-App Update Feed**:
   - Watch the `Release Android APK` run triggered on `main`:
     `gh run list --repo peterxiemin/game-mgss --workflow release.yml --limit 3`
     `gh run watch <RUN_ID> --repo peterxiemin/game-mgss --exit-status`
   - Confirm `https://api.github.com/repos/peterxiemin/game-mgss/releases/latest` exposes the new `v*` tag and `haunted-dorm-v*.apk` asset.
   - Sync local `main` and tags: `git checkout main && git pull --ff-only origin main && git fetch --tags`.
