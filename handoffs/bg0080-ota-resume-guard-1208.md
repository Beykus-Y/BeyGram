# Handoff for bg0080-ota-resume-guard-1208 (Refs #1522)

- Updated | 08.12.2026, 16:08 (UTC+7)
- Agent and status | DeepSeek V4.1 Flash, complete; no product change required
- Goal and deadline | Verify whether an ordinary About-screen resume still cancels an in-flight update check
  at DEV `ecdb3beded9465445a926bebe4da5ddc12cbf66d`. No deadline was supplied.
- Scope and permissions | OTA resume path only, isolated worktree. No production, release, merge, issue
  close, package/signature/version/channel/epoch change, APK build or actual installation.

## Repository state

- Checkout: `/var/lib/jarvis-worker/worktrees/bg0080-ota-resume-guard-1208`
- Branch: `jarvis/bg0080-ota-resume-guard-1208`
- Base and code HEAD: `ecdb3beded9465445a926bebe4da5ddc12cbf66d` (same as `origin/DEV` at verification)
- Working tree was clean before this handoff.
- Product diff is empty. This branch adds only this handoff document.

## Completed and verified

- The reported cause was already corrected on DEV by PR #1729, merge
  `759535de0122c99d58e58342ac714d2e17a7e14f` ("Keep automatic update checks running when About resumes").
  `git merge-base --is-ancestor 759535de0 HEAD` succeeds, and the relevant update files have no diff between
  that merge and the exact base SHA.
- The resume path is now passive:
  `StableUpdatesScreen` ON_RESUME -> `StableUpdatesViewModel.onReturnedToApp()` ->
  `UpdateCoordinator.onReturnedToApp()` -> `onInstallerReturn(mutableState.value.status)`.
  Only `AwaitingInstaller` and `PermissionRequired` invoke reconciliation through `start`.
  `Idle`, `Checking`, `Current`, `Available`, `Downloading`, `Verifying`, `Ready`, `PreparingInstall`,
  `Installed` and `Failure` do not touch the operation slot or displayed state.
- Explicit Check now remains a user action: the card/top-bar calls `model.check()` -> `coordinator.check()`
  -> `start`, so only an explicit tap has the existing priority over an unattended check.
- Required installer/permission reconciliation is retained:
  - `AwaitingInstaller`: reads the installed version code, finishes only when it reaches the release code,
    otherwise restores `Ready` with `NotInstalledYet`.
  - `PermissionRequired`: re-reads install permission; a granted permission only sets `PermissionGranted`,
    and the actual install still needs the user's Continue tap.
- The #1681 durable handoff is intact: `UpdateCoordinator.install()` persists the handoff with
  `recordHandoffBeforeLaunch` on IO before `launchInstaller`; a failed write returns to `Ready` with
  `LaunchFailed`. `UpdateStateStoreHandoffTest` covers committed, failed and retried persistence.
- Package/signature/version/channel/epoch rules, APK provenance checks and storage epoch were not touched.
  No APK was built, signed, installed or published, and no Telegram session/data was accessed.

## Tests and CI evidence

- `app/src/test/java/com/beykus/beygram/data/update/UpdateInstallerReturnTest.kt` (added by #1729) covers both
  regressions: an ordinary resume leaves an in-flight `Job` active, and only `AwaitingInstaller` /
  `PermissionRequired` request reconciliation.
- PR #1729 CI: Android release run `47946745707`, head `5ce541c728fcf5ef569b94042d4e0e69a0a1b775`,
  Build APKs **success** (23m32s).
- Merge-push CI at `759535de0`: Android DEV channel run `47950541484`, **success**.
- Exact base SHA `ecdb3bede`: Android DEV channel run `48010499194`, **success**; Unit tests job
  `147287558713` **success** (07:26–07:32 UTC, BUILD SUCCESSFUL). No local heavy Gradle was run on the panel.
- `git diff --check` is expected clean; only documentation was added after the exact SHA.

## Incomplete and blocked

- No physical-device run or actual installer launch was performed, by instruction. This is not needed to
  establish that #1729 removed the cancellation path, but the existing CI is JVM-level evidence, not a
  device acceptance run.
- `UpdateInstallerReturnTest` exercises the pure gate helper rather than a full coordinator with a mocked
  network source. The production path is only the direct call shown above; no second resume path exists.

## Public status

- No new issue or PR was opened and #1522 was not modified. #1729 is already merged and is the public fix;
  no public status update is pending. No merge or issue close was performed.

## Next steps

1. If a build still shows the cancellation, first verify it includes `759535de0` (DEV builds before this
   merge are expected to have the old behavior).
2. If it reproduces at `ecdb3bede` or later, capture the exact status/sequence and logcat; do not duplicate
   #1729 without a demonstrated second path.
3. Keep the #1681 handoff and installer/permission reconciliation unchanged in any follow-up.
