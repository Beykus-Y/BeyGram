# BeyGram: preserve the user's Android session

- The connected phone contains the user's real Telegram account. Preserve application data and the TDLib database during all development work.
- Update the existing Dev application only with `adb install -r`. Keep its application ID and signing key stable.
- Never uninstall the user's application, clear its data (`pm clear`), delete/reset its TDLib database, or fall back to a clean install unless the user explicitly authorizes that exact destructive action.
- Do not run `connectedAndroidTest`, `connectedDevDebugAndroidTest`, or other instrumentation/install workflows against the user's existing Dev/Prod package. Such workflows may uninstall/reinstall the target and erase its account. Run device tests only on an emulator or a separate test application ID with isolated data.
- If an update fails because of a signature/version conflict, stop the installation and explain the conflict. Do not fix it by removing the installed application.
- Building an APK does not authorize resetting application data. Do not claim the account/session was preserved without verifying it.

## Local Android tools

- SDK: `C:\Users\Beykus\AppData\Local\Android\Sdk`
- ADB: `C:\Users\Beykus\AppData\Local\Android\Sdk\platform-tools\adb.exe`
- Dev package: `com.beykus.beygram.dev`
- Prod package: `com.beykus.beygram`

## Visual regression testing

- Use the existing Roborazzi + Robolectric Native Graphics suite for visual changes. Render production Compose with synthetic state and a plain test Application. Do not connect a real Telegram session or install an APK for screenshot tests.
- Linux: run `./gradlew :app:testDevDebugUnitTest -Pscreenshots=compare --tests '*RelevantScreenshotTest'`. Windows: run `.\scripts\visual-tests.ps1 -Mode compare -TestPattern '*RelevantScreenshotTest'`.
- For review PNGs in GitHub Actions, label an in-repo pull request `capture-stealth` for Stealth or `capture-screenshots` for the existing visual suite. Open **Artifacts** in the completed run. These opt-in captures do not replace normal CI. Use `record-screenshots` only for intentional, reviewed changes to committed goldens.
- Use a pinned revision and matching JDK, SDK, Robolectric, theme, viewport, font scale, and synthetic state for strict comparisons. See [the reproducibility guide](docs/screenshot-tests.md).

## Autonomous agent work

Use this workflow for local coding-agent sessions. Read this file explicitly if the runner does not load it automatically. Follow the Android session and visual testing rules above throughout.

### Start and resume

1. Confirm the goal, acceptance criteria, authorized actions and any deadline. Record the linked issue and pull requests when available. Check the actual time before estimating how much work fits.
2. Run `git status --short --branch` and `git worktree list` in the selected checkout. Verify the current `DEV`, the intended base and `HEAD`. Fetch or inspect the remote when available. Use an isolated branch or checkout when concurrent work could overlap, and preserve existing edits.
3. Before editing shared files, check overlapping branches and pull requests. Confirm which agent owns an unfinished PR before changing its branch. When ownership is unclear, record the overlap and work on an independent slice.
4. On takeover, read the current Markdown handoff and compare its timestamp, branch and SHA with the actual checkout, remote, PR and test results. Read new owner instructions on GitHub. If the handoff is missing or stale, reconstruct the current state from those sources and record any gaps.

### Progress and blockers

Keep an ordered queue of useful work and the checks each stage needs. After a meaningful stage, verify the result, checkpoint it, update the queue and take the next authorized item. A passing check or merged PR completes only the stage it covers. While CI runs, continue independent review, tests or a separate slice without changing the head under test. Once implementation is complete, use remaining authorized time to investigate regressions, performance, documentation or acceptance where useful work remains.

For each blocker, record the affected step, what was checked, the input or permission needed, and what can proceed independently. Missing hardware or live API access leaves the related acceptance item pending. Use available JVM tests, synthetic visual testing and static checks where applicable, and report what each check establishes. If the entire assignment is blocked, record the alternatives you tried and why they cannot advance it.

Verify authorization for the exact target before publishing, merging, releasing or touching user data. Check the intended base, current PR head, CI and required reviews before merging, and repeat those checks if the head changes. Keep unfinished checkpoints out of `DEV`.

### Time and owner feedback

| When | Action |
| --- | --- |
| At start and on resume | Check the actual clock and read the linked issue or PR. Record the deadline and its source when one was given. |
| About every 15 minutes of active work | Check the clock and new owner feedback on GitHub. |
| About every 20 minutes of active work | Save the Markdown handoff. |
| At a meaningful stage transition, after a long operation, at a major decision or blocker, before and after opening or merging a PR, on takeover, and before stopping | Check the clock and related owner feedback, update the handoff, and synchronize any changed public status. Before merging or another consequential action, also verify the state and permissions it depends on. |

Use the intervals as reminders during active work. Check at the next safe opportunity if an operation or uninterrupted work runs past one. Keep working between checks and resume the workflow when a long-running tool returns control. Avoid idle waiting solely to meet an interval, duplicate updates when the state has not changed, and background polling solely for this schedule. If a limit or deadline is approaching, save a handoff sooner.

Verify that new directions come from the owner or a delegate named by the owner. Record accepted changes in the Markdown handoff and update the plan. If instructions conflict or change permissions materially, ask for clarification and continue any independent work already authorized. If GitHub is unavailable, record when it was last checked, which updates are pending, and continue authorized work that does not depend on fresh remote state. GitHub comments can reach an active agent with access. Resuming a stopped process requires a separate action.

Use 24-hour UTC+7 in owner-facing reports, handoffs and GitHub updates. Convert the source timestamp or offset, including across midnight. Preserve original Git and CI timestamps where they help reproduce an observation. Keep the system timezone and machine logs intact. If actual time cannot be verified, state that and leave the timestamp unresolved. Record any explicit owner override.

```powershell
[DateTimeOffset]::UtcNow.ToOffset([TimeSpan]::FromHours(7)).ToString(
    "dd.MM.yyyy, HH:mm '(UTC+7)'",
    [Globalization.CultureInfo]::InvariantCulture
)
```

```sh
TZ=Etc/GMT-7 date '+%d.%m.%Y, %H:%M (UTC+7)'
```

### Markdown handoff and GitHub issue

Keep one current Markdown handoff per issue at `handoffs/<issue-number>.md` in the agreed isolated working branch. It is the primary record for continuing work. When publication is unavailable or unauthorized, use the agreed persistent local path, such as `reports/handoffs/<issue-number>.md` next to the checkout. Record the exact path and local-only status and tell the next agent how to access it. Use a task identifier if there is no linked issue. If the working branch backs a product PR, use an authorized companion branch or the agreed local path for the handoff so updates stay out of the product diff and the tested head stays stable. Keep routine handoffs out of product PRs and `DEV`.

The linked GitHub issue carries the public status. When posting is authorized, save and verify the Markdown handoff first, then summarize its changed milestones, verified results, active blockers and next steps in the issue. Include the UTC+7 timestamp and link to the earlier checkpoint, tested commit, PR or shareable handoff revision when useful. Keep status, SHA, test results and outstanding acceptance checks consistent across both records. Update the issue at key events that change public status. A periodic snapshot with no public change needs only a Markdown update.

Reconcile any discrepancy against the actual repository, owner instructions and test evidence. Correct the Markdown first, then correct or supersede the public status if authorized. When GitHub is unavailable or posting is unauthorized, mark the public update as pending in Markdown and reconcile it when access and permission allow. Never claim both records are synchronized while an update is pending. Keep secrets, personal data and private artifacts out of both records and Git history.

Checkpoint unfinished work only in the authorized isolated branch. Stage only owned changes. Before publishing, verify that the destination is authorized and that the next agent can find the note and the revisions it names. Record any local edits or unpublished checkpoints explicitly.

#### Handoff template

```markdown
# Handoff for #<issue>

- Updated | <DD.MM.YYYY, HH:mm (UTC+7)>
- Agent and status | <agent, active / waiting / blocked / transferred / complete>
- Goal and deadline | <goal, acceptance criteria, deadline and its source or none>
- Scope and permissions | <allowed changes, limits, approvals and source>

## Repository state

- Checkout, branch, base SHA, HEAD SHA and last known DEV SHA
- Worktree state and local-only edits or checkpoints
- Published commits and PR links with head SHA and current status

## Completed and verified

- What changed and where
- Decisions, rationale and relevant alternatives or sources
- Test commands, outcomes, tested SHA and CI links

## Incomplete and blocked

- Remaining work, known defects and risks
- Affected step, verified blocker and action or permission needed
- Physical acceptance and other checks still outstanding

## Public status

- Issue link and last synchronized UTC+7 timestamp or pending reason

## Next steps

1. Start with <specific action, file or command>.
2. Continue with <remaining priorities and prerequisite checks>.
```

### Stop or transfer

End at the agreed deadline, on the owner's instruction, after completing all useful authorized work, or when a blocker or technical limit leaves no safe next step. As the deadline approaches, finish a safe stage or save a resumable partial checkpoint. At a controlled stop, save and verify the handoff and synchronize changed public status subject to permission. Report the actual time, current branch and SHA, completed work, stop reason, remaining items and next action. For an unfinished run, include its link and last observed state. After a sudden limit or shutdown, the next agent can recover from the last durable checkpoint and confirm what changed since it was saved.

### Pilot scenarios

- **Owner unavailable.** Continue authorized stages within the agreed window and record decisions and time checks.
- **CI pending.** Keep the tested SHA stable, continue independent work and check the result before integration.
- **Android device unavailable.** Run eligible local checks and leave the physical acceptance item open.
- **Session interrupted.** Recover from the latest durable note and verify current Git and CI facts before continuing.
- **Agent takes over an open PR.** Confirm ownership, shared access, exact SHA, pending changes and permissions before writing.
- **Machine uses another timezone.** Convert `2026-12-01T22:30:00Z` to `02.12.2026, 05:30 (UTC+7)` without changing the machine clock.
- **Deadline reached.** Save the current state and report which parts are complete or pending.
- **GitHub status falls behind.** Record the pending update in Markdown, then reconcile the public summary when access and permission allow.
