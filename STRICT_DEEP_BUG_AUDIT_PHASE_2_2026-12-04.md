# Strict: Deep Bug Audit Phase 2 (2026-12-04)

Audited revision: `3fc4f8f` ("Workout scheduling - 13") on `develop`. Production sources match Phase 1's `e35e3e1`; `3fc4f8f` only added the Phase 1 report and `audit/2026-12-04-repro/` artifacts.

This phase extends coverage into previously unaudited areas, independently re-verifies the highest-risk Phase 1 findings, and challenges unsafe or incomplete proposed corrections. No production code, existing tests, schemas or migrations were changed. Phase 1 artifacts were preserved. New reproduction tests live in `audit/2026-12-04-phase2-repro/`.

---

## 1. Executive Summary

Phase 1's top entitlement and billing defects still hold on current `develop`. BUG-01, BUG-02, BUG-03 and BUG-04 were re-run successfully. The Phase 1 proposed direction for BUG-01 (treat untrusted Founder authority as unknown/defer) is correct; automatic repair of every `ENTITLEMENT` stop is not.

New confirmed defects are fewer and more focused: an extra-set position collision that can crash mid-workout, a hub-picker ghost caused by suspended legacy rows, wall-clock timer alarms that fire when the UI still shows remaining time, and a migration-24→25 unique-index failure on duplicate nominal identities. Free-access analysis shows BUG-21 is a crafted-backup bypass; a legitimate former-Pro restore correctly opens a Required selection period.

Statistics/volume, account isolation, Health Connect, widgets, Progress photos and most backend admin surfaces did not yield additional high-severity confirmed defects under this pass. The largest remaining structural risk is still entitlement reconciliation plus long-history portable backup.

### Counts (Phase 2 only; no inflation of Phase 1 IDs)

| Severity | Confirmed (reproduced) | Confirmed (code trace) | Highly probable | Unverified |
|---|---|---|---|---|
| High | 0 | 0 | 0 | 0 |
| Medium | 2 | 1 | 1 | 0 |
| Low | 3 | 2 | 2 | 4 |
| **Total** | **5** | **3** | **3** | **4** |

Product decisions A-01…A-08 were behaviorally mapped; none were decided. BUG-21 remains a Low confirmed defect for crafted archives, not a Free-rule grandfathering path.

### Top Phase 2 conclusions

1. **Do not auto-reopen all `ENTITLEMENT` stops.** Wrongly stopped activations cannot be distinguished from legitimate loss stops without new provenance. Prefer forward-looking unsuspend of rows whose dates are covered while Pro, plus a one-time repair gated by continuity evidence.
2. **Unknown authority must defer.** Founder cache trust lapse is unknown, not verified loss. Play empty-while-refreshing is already deferred; Founder-only users fall through to `ObservedLoss` today (BUG-01 still confirmed).
3. **Portable backup needs a streaming architecture**, not refuse-export alone and not unbounded in-memory restore.
4. **Auto Backup intentionally omits progress photos and entitlement caches.** Device transfer without a portable ZIP loses photos; account DBs are included and are the Auto Backup size risk.

---

## 2. New Confirmed Bugs

### P2-BUG-01: `addExtraSet` position collision after a position gap
<a id="p2-bug-01"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Maps to Phase 1:** upgrades **U-01**.
- **Files:** `data/repository/WorkoutSessionRepository.kt` lines 887–928 (`position = existing.size`); unique index `index_workout_session_sets_sessionExerciseId_position`.
- **Faulty path:** After a gap (for example incomplete reindex after `removeExtraSet`, process death mid-update, or manual corruption), `existing.size` can equal an occupied position. Insert hits the unique index; the exception is not mapped to `SessionMutationResult`.
- **Reproduction:** `Phase2AddExtraSetPositionCollisionTest`.
- **Expected:** next extra set uses `max(position)+1` (as `addExtraExercise` already does) inside a transaction that reindexes.
- **Actual:** SQLite UNIQUE failure.
- **Impact:** Active workout can throw in `viewModelScope`; user cannot add a set until restart/workaround.
- **Minimal correction:** `position = (existing.maxOfOrNull { it.position } ?: -1) + 1`; reindex inside the same transaction as delete.
- **Regression:** invert the repro so the insert succeeds with positions `0,1`.

### P2-BUG-02: Entitlement-suspended legacy row hides the plan from the Workout hub picker
<a id="p2-bug-02"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Maps to Phase 1:** upgrades one **U-11** item; related to **BUG-10**.
- **Files:**
  - `domain/workout/QuickStartAssembler.kt` lines 16–27 (hides template ids present in today's PLANNED rows)
  - `domain/workout/StartWorkoutGrouping.kt` lines 41–48 (`pickerTemplates` returns `grouped.available` when `canSchedule`)
  - Legacy `ScheduledWorkout.status` treats `sessionStatus == null` as PLANNED even when the underlying row is entitlement-suspended
- **Faulty path:** A suspended occurrence still surfaces as a PLANNED legacy row for today. The assembler removes that template from `remainingTemplates`. With Advanced Planning enabled, the hub picker therefore omits the plan, while start-from-scheduled rejects Suspended.
- **Reproduction:** `Phase2SuspendedRowHidesPickerTemplateTest`.
- **Expected:** suspended rows do not consume the template's picker slot (or they appear as non-startable with an alternate start path).
- **Actual:** plan disappears from ordinary start while the scheduled ghost cannot be started.
- **Impact:** Paying users hit by BUG-02/BUG-01 lose both calendar visibility and the fallback start entry for that plan.
- **Minimal correction:** exclude entitlement-suspended (and cancelled) rows from QuickStart hide-sets; keep BUG-10 Overview filtering.
- **Regression:** invert the repro so the picker still lists the template.

### P2-BUG-03: Work/rest alarms use wall clock while remaining time uses elapsedRealtime
<a id="p2-bug-03"></a>
- **Severity:** Medium (code-trace + unit proof of divergence). **Confidence:** Confirmed by reproduction test of the divergence; alarm scheduling path traced.
- **Files:**
  - `domain/workout/WorkTimer.kt` `WorkTimerLogic.started` / `remaining` (monotonic deadline)
  - `ui/workout/RestTimerEffects.kt` lines 61–69 and 87–95 (`AlarmManager.RTC_WAKEUP` with `deadlineWallClockMillis`)
  - `RestTimerAlarmReceiver` lines 239–266 (no DB re-check of generation/session)
- **Faulty path:** After a forward clock jump, wall deadline is in the past while `elapsedRealtime` still has remaining time. The RTC alarm fires, posts completion UI/sound, and can claim the completion ledger early.
- **Reproduction:** `Phase2WorkTimerWallClockAlarmTest`.
- **Expected:** background completion tracks the same monotonic clock as on-screen remaining time, or the receiver re-validates against stored deadlines/generation.
- **Actual:** clocks can disagree; receiver does not consult Room.
- **Impact:** early "work/rest complete" notifications; possible double cues with the in-app player; interacts with Phase 1 U-08/U-09.
- **Minimal correction:** schedule with `ELAPSED_REALTIME_WAKEUP` when possible, or re-check session generation + monotonic deadline in the receiver before notifying.
- **Regression:** keep the divergence unit test; add a receiver guard test once a seam exists.

### P2-BUG-04: Migration 24→25 aborts when historical rows share `(activationId, slotId, nominalDate)`
<a id="p2-bug-04"></a>
- **Severity:** Low (exposure limited; schemas 24 and 25 were never both in a tagged release). **Confidence:** Confirmed by reproduction test.
- **Files:** `data/local/DatabaseMigrations.kt` `MIGRATION_24_25` lines 1022–1031.
- **Faulty path:** v24 unique key was `(activationId, slotId, periodIndex)`. Duplicate nominal identities with different `periodIndex` are legal under v24. `CREATE UNIQUE INDEX ... nominalDate` then fails; Room aborts the upgrade. Destructive fallback must not be used.
- **Reproduction:** `Phase2Migration24To25DuplicateNominalTest`.
- **Expected:** pre-dedupe or rewrite colliding rows before creating the index; leave originals recoverable.
- **Actual:** migration throws.
- **Impact:** Internal/dev databases with colliding rows cannot upgrade. Production exposure is low if no v24 build shipped with such data.
- **Minimal correction:** before the new index, detect collisions and keep the row with the latest `createdAt` (or cancel duplicates) inside the migration transaction; never wipe the DB.
- **Regression:** the current failing fixture should pass after the repair.

### P2-BUG-05: Crafted Free-access `NotRequired` keeps over-limit plans accessible (BUG-21 refined)
<a id="p2-bug-05"></a>
- **Severity:** Low. **Confidence:** Confirmed by reproduction test.
- **Maps to Phase 1:** **BUG-21** still valid; severity/product framing refined.
- **Files:** `domain/entitlement/FreeAccess.kt` `reconcile` / `decide` (lines 61–125, 318–340).
- **Actual Free rules:**
  - Over-limit Free users land in `Required` and get no plan access until selection.
  - `phase == NotRequired` grants access to **all** current plans (`decide` lines 108–115).
  - Former Pro (`lastKnownPro == true`) on restore opens a new period via `openPeriod`, which becomes `Required` when over limit.
- **Reproduction:** `Phase2FreeAccessBackupSemanticsTest`.
- **Conclusion:** Retained Pro-era content is **not** automatically inaccessible. Legitimate Pro→Free restore forces selection. The bypass requires a crafted archive with `lastKnownPro=false` and `phase=NotRequired` while over the limit. That still violates current Free access rules for never-Pro / already-Free periods.
- **Minimal correction:** on restore/reconcile, if `!grantsPro && exceedsLimits && phase==NotRequired`, reopen `Required` (or auto-confirm oldest). Do not revoke already-Confirmed selections without a product decision.
- **Regression:** keep both tests in the Phase 2 suite.

### P2-BUG-06: Stale rest/work completion notifications after discard (U-08 upgraded)
<a id="p2-bug-06"></a>
- **Severity:** Low. **Confidence:** Confirmed by deterministic code trace.
- **Files:** `RestTimerAlarmReceiver` (`RestTimerEffects.kt` 239–266). Cancel paths exist in `ActiveWorkoutViewModel` discard/finish, but any missed cancel or process-death window leaves an alarm that only checks the in-process completion ledger.
- **Expected:** receiver ignores alarms whose session is gone or whose generation no longer matches stored work/rest generation.
- **Actual:** notification posts whenever the alarm fires.
- **Minimal correction:** load session; require matching generation and non-terminal status before notify.

### P2-BUG-07: Docs say account deletion sets `claim_blocked`; code clears it
<a id="p2-bug-07"></a>
- **Severity:** Low (policy/docs defect with security implication if docs were intended). **Confidence:** Confirmed by code/docs inspection.
- **Files:**
  - `backend/.../account/JdbcAccountDeletionStore.java` lines 62–71: `claim_blocked = false`
  - `docs/play-release-readiness.md` lines 299 and 309: say the flag is set and later verify conflicts
- **Impact:** If the product intent is "token cannot be attached to another account", the code is wrong. If the intent is "token may be claimed by a new Strict user after deletion", the docs and public wording are wrong. Tests assert `FALSE`.
- **Minimal correction:** pick one policy; align SQL, docs, admin copy and a regression IT.

### P2-BUG-08: Android Auto Backup omits progress photos (accepted platform limitation with user impact)
<a id="p2-bug-08"></a>
- **Severity:** Low (documented allowlist behavior; still a real restore gap). **Confidence:** Confirmed by code/XML inspection.
- **Files:** `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, `ProgressPhotoStore` under `progress_photos_$userId`, `StrictBackupAgent`.
- **Actual:** Auto Backup / device-transfer include `strict_user_data` account DBs and a few preference files. They do **not** include `progress_photos_*`, session ciphertext, Founder/Play caches, or the Founder outbox.
- **Impact:** Cloud/device restore without a portable ZIP restores workouts/measurements but not photos. Photo metadata rows can point at missing files until recover/original paths run.
- **Minimal correction:** product copy that Auto Backup is not a full photo backup; keep portable ZIP as the photo path; optionally add encrypted photo include if quota allows.

---

## 3. New Highly Probable Bugs

### P2-H-01: Overview / hub inconsistency for suspended recurring identities remains after BUG-10 partial surface
- **Severity:** Medium. **Confidence:** Highly probable (assembler confirmed; Overview day-sheet already BUG-10).
- **Notes:** P2-BUG-02 proves the hub path. Any UI that projects legacy PLANNED without `entitlementSuspendedOn` will keep ghosting.

### P2-H-02: Account deletion wipes device-scoped Founder entitlement cache for the whole device
- **Severity:** Low. **Confidence:** Highly probable.
- **Files:** `AccountLocalDataEraser.kt` lines 46–49 (`DEVICE_SCOPED_FOUNDER_FILES`).
- **Trigger:** Delete account A while the device-scoped cache file still holds B after a rapid switch, or delete A then immediately sign in B offline.
- **Expected:** erase only rows for the deleted user id.
- **Actual:** the entire `founder_entitlement_cache.preferences_pb` file is deleted.
- **Mitigation already present:** cache is user-bound in memory and `retainAccount`/`drop` on session change; offline Founder Pro for B may still flicker until refresh.

### P2-H-03: Widget shows empty heatmap after logout until next update, then can briefly show the previous account if container rebuild races
- **Severity:** Low. **Confidence:** Highly probable.
- **Files:** `HeatmapWidgetState.load` returns empty when `container == null`; logout cancels WorkManager and restarts the process.
- **Notes:** Process restart makes durable cross-account leakage unlikely; stale Glance state until refresh is the realistic issue.

---

## 4. Remaining Unverified Risks

- **P2-U-01:** Android Auto Backup 25 MB quota vs multi-year account DBs in `strict_user_data` (no measured fixture in this pass).
- **P2-U-02:** Health Connect duplicate external ids across timezones / history-permission revocation mid-import (gateway handles availability; no failing fixture built).
- **P2-U-03:** Founder outbox H-04 (post-commit enqueue after finish) still process-death sensitive; not newly reproduced.
- **P2-U-04:** Cycle-edit leaving old materialized future rows (Phase 1 U-11) — code comments and repository shape support it; not re-proven with a Phase 2 test.

---

## 5. Independent Verification of Phase 1 Findings

Audited HEAD production code equals Phase 1 for these paths. Repros were copied temporarily into source sets, run, then removed.

| ID | Verdict on `3fc4f8f` | Evidence | Notes on Phase 1 proposed fix |
|---|---|---|---|
| BUG-01 | **Still confirmed** | `AuditFounderTrustScheduleStopTest` PASS | Treating untrusted Founder as UNKNOWN/defer is correct. Must also prevent `ObservedLoss` for Founder-only users when `refreshFinished` and no Play snapshot (`subscriptionUnverified` lines 347–348). Do **not** grant Pro while unknown. |
| BUG-02 | **Still confirmed** | `AuditVerifiedGapResuspendsNewRowsTest` PASS | Bounding judgment to `[startsOn, stoppedOn)` and never suspending while `grantsPro` covers the row date is correct. |
| BUG-03 | **Still confirmed** | `AuditLinkedSubscriptionSelectionIT` PASS | Prefer entitled row / latest expiry; `updated_at` ordering remains wrong. |
| H-01 | **Still highly probable** | Code trace only | Client `confirmLinked` can persist a verified not-entitled snapshot; cascade to scheduling stop remains plausible. Needs end-to-end run. |
| BUG-04 | **Still confirmed** | `AuditBackupExportExceedsRestoreLimitTest` PASS | See §7 for sustainable backup — refuse-export alone is not enough. |
| BUG-11 / H-02 | **Still probable** | Not re-timed | Post-commit photo failure and restore/recovery races unchanged. |
| H-03 | **Still probable** | `AccountDatabaseMigrator` lines 71–80 | Kill between destination write and marker still leaves both locations. |
| H-04 | **Still probable** | Finish then outbox enqueue | Unchanged. |
| U-01 | **Upgraded → P2-BUG-01** | New repro | |
| U-02 | **Still unverified** | Code still lacks restore mutex / active-session guard | |
| U-11 (picker / Overview / ledger / cycle) | **Partially upgraded** | P2-BUG-02 confirms picker hide; Overview already BUG-10; others remain U | |
| U-08 / U-09 | **Partially upgraded** | P2-BUG-03 / P2-BUG-06 | |

### Entitlement authority model (verification)

Current reconciler distinguishes poorly:

1. **Verified active Pro** → `coverage.grantsPro` / continuity covered → ledger open; no suspensions.
2. **Verified loss** → `!grantsPro` and not `subscriptionUnverified` → stops/suspensions (`ObservedLoss` or known end).
3. **Temporarily unknown** → intended `Deferred`, but Founder trust lapse clears the cache to empty and looks like (2).

Required invariant for fixes: unknown must not irreversibly stop schedules, and must not unlock Pro feature gates.

---

## 6. Phase 1 Findings That Should Be Corrected, Downgraded or Withdrawn

| ID | Phase 2 action |
|---|---|
| U-01 | **Promote** to confirmed Medium (**P2-BUG-01**). |
| U-11 picker-hide | **Promote** to confirmed Medium (**P2-BUG-02**). |
| U-08 | **Promote** to confirmed Low (**P2-BUG-06**); pair with P2-BUG-03. |
| BUG-21 | **Keep**, refine narrative: not "Pro data must become inaccessible"; crafted `NotRequired` bypass vs legitimate Required reopen (**P2-BUG-05**). |
| A-03 | **Keep as product decision**, but behavior is now **reproduced** (`Phase2DeactivateMovedOccurrenceTest`). |
| A-08 | **Keep as product decision**, code/docs mismatch confirmed (**P2-BUG-07**). |
| None withdrawn | No Phase 1 High finding was false on this HEAD. |

---

## 7. Unsafe or Incomplete Proposed Fixes from Phase 1

### 7.1 Automatic repair of all `ENTITLEMENT` stops — unsafe as stated

Phase 1 recommended a one-time repair that reopens wrongly stopped activations. Problem: the durable state after BUG-01/BUG-02 is identical to a real Pro loss:

- `stopReason = ENTITLEMENT`
- `entitlementSuspendedOn` set
- no flag recording "authority was unknown" vs "Play said expired"

**Safe-enough repair options (smallest first):**

1. **Forward unsuspend only:** while `grantsPro` and continuity shows coverage for a row's `scheduledDate`, clear `entitlementSuspendedOn` for outstanding PLANNED rows. Do not rewrite `stoppedOn`.
2. **Evidence-gated reopen:** reopen an activation only if continuity history shows uninterrupted coverage from `stoppedOn` through now **and** a new activation is not already open for that schedule. Still imperfect for temporary Founder offline windows that overlapped a real lapse.
3. **Versioned repair marker:** ship a one-shot repair that only touches rows suspended/stopped before a known bad app version **and** currently covered — accept residual false positives as support-handled.

Do **not** reopen USER/COMPLETED stops. Do **not** invent coverage history.

### 7.2 BUG-01 "untrusted ⇒ UNKNOWN" — correct but incomplete

Also required:

- Founder-only path must defer when last cache exists but `trusted()` is empty and backend refresh has not confirmed `founderLifetime=false` / 401.
- Startup order: reconcile after account-authority refresh attempt (Phase 1 already noted).
- Feature gates must still treat untrusted Founder as not Pro.

### 7.3 BUG-04 refuse-export-only — incomplete long-term product fix

Refusing export above 16 MiB prevents silent traps but caps history. Removing the restore cap without replacement risks OOM and half-applied restores.

**Sustainable direction:**

1. **Export:** stream `data.json` (no pretty-print), write ZIP entry incrementally, enforce soft warnings and hard caps separately (entries/photos vs JSON bytes).
2. **Restore:** stream-parse JSON (JsonReader), apply in FK-ordered batches inside a single DB transaction with a preflight disk-space check; reject with resume marker rather than committing then failing photos.
3. **Large histories:** optional multi-part archives (`data-1.json`…`) or SQLite snapshot + photo pack with explicit schema version; keep old single-file readers for `MIN_SUPPORTED_SCHEMA_VERSION`.
4. **Validation:** CRC/size per entry before mutation; photo restore staging already exists — finish the commit/rollback story (BUG-11).
5. **Compatibility:** keep 16 MiB readers temporarily while writers emit streamable format flagged in `manifest.json`.

### 7.4 BUG-03 client hardening alone — incomplete

Fix backend selection first. Client should ignore a verified `entitled=false` snapshot when local Play still shows an active purchase for another token in the same process (H-01), but must not invent entitlement when Play is empty and refresh finished.

---

## 8. Test Execution and Reproduction Evidence

### Phase 1 re-verification (temporary copy into source sets, then removed)

| Test | Result | Proves |
|---|---|---|
| `AuditFounderTrustScheduleStopTest` | PASS | BUG-01 |
| `AuditVerifiedGapResuspendsNewRowsTest` | PASS | BUG-02 |
| `AuditBackupExportExceedsRestoreLimitTest` | PASS | BUG-04 |
| `AuditOverviewDaySheetScheduleRowsTest` (2) | PASS | BUG-10 / BUG-12 |
| `AuditLinkedSubscriptionSelectionIT` | PASS | BUG-03 |

### Phase 2 reproductions (`audit/2026-12-04-phase2-repro/`)

Final combined run: **7 tests, 0 failures**.

| Test class | Proves |
|---|---|
| `Phase2AddExtraSetPositionCollisionTest` | P2-BUG-01 / U-01 |
| `Phase2SuspendedRowHidesPickerTemplateTest` | P2-BUG-02 / U-11 |
| `Phase2WorkTimerWallClockAlarmTest` | P2-BUG-03 |
| `Phase2Migration24To25DuplicateNominalTest` | P2-BUG-04 |
| `Phase2FreeAccessBackupSemanticsTest` (2) | P2-BUG-05 / BUG-21 / Free rules |
| `Phase2DeactivateMovedOccurrenceTest` | A-03 behavior |

To rerun:

1. Copy `audit/2026-12-04-phase2-repro/app/src/test/java/app/mymusclemap/audit/phase2/` → `app/src/test/java/app/mymusclemap/audit/phase2/`.
2. `gradlew.bat :app:testDebugUnitTest --tests "app.mymusclemap.audit.phase2.*"`.
3. Remove the copy afterwards.

---

## 9. Product Decisions Requiring Clarification

### A-01 — Zero completed-set workouts finish as COMPLETED
- **Actual:** `finishActiveSession` allows skip-remaining with zero completed sets; counts toward goals/streaks/Founder/achievements. CSV import rejects the same shape.
- **Affected:** Journal, Statistics adherence (completed sessions), Achievements, Founder outbox, weekly goals, Overview marks.
- **Change either way:** If disallowed, migrate existing zero-set COMPLETED rows or exempt them from badges; if allowed, align CSV import and help text.

### A-02 — Older backups delete goals/schedules
- **Actual:** `replaceAll` deletes goals/schedules unconditionally; reinsert only when schema present. Photos guarded.
- **Consequence of changing:** Restoring v6–old archives could keep modern goals (may surprise) or keep deleting (current).

### A-03 — Moved occurrences survive deactivation *(reproduced)*
- **Actual:** `cancelOutstandingFrom` uses `COALESCE(nominalDate, scheduledDate) >= stoppedOn`. Occurrence moved past stop with earlier nominalDate survives and stays projected.
- **Affected:** Plan calendar, adherence missed counts, Overview.
- **Change:** Cancel by `scheduledDate` would remove intentionally postponed work; cancel both would need UX copy.

### A-04 — Deleted/archived template occurrences count as missed
- **Actual:** Projection keeps them; adherence counts missed; Plan still offers replace/skip.
- **Change:** Excluding them lowers missed % and hides debt.

### A-05 — Deleted workouts still count for Founder
- **Actual:** Outbox is not removed on local workout delete; H-04 race can enqueue after delete.
- **Change:** Removing on delete needs server-side revoke support or accept permanent credit.

### A-06 — Ramp-up sets create multiple PR Hunter events
- **Actual:** Tests assert deliberate behavior.
- **Change:** Would need event coalescing and possibly badge recalculation.

### A-07 — `draftPayload` not exported
- **Actual:** In-progress drafts lost on backup restore.
- **Change:** Exporting drafts risks restoring stale active sessions; needs activeLock policy.

### A-08 — `claim_blocked` on account deletion *(code/docs conflict)*
- See **P2-BUG-07**. Choose: block re-claim forever vs allow new Strict user to claim after deletion.

### BUG-21 / Free access
- Current rules do **not** require Pro-era plans to become inaccessible after downgrade; they require selection when over limit.
- Crafted `NotRequired` is the defect; grandfathering all Pro plans without selection would be a separate product change.

---

## 10. Updated Combined Recommended Fix Order

References: Phase 1 IDs and Phase 2 `P2-*` IDs.

1. **BUG-02**, then **BUG-01** (with proper UNKNOWN deferral), then **P2-BUG-02** + **BUG-10** (suspended row visibility). Evidence-gated unsuspend; no blanket ENTITLEMENT reopen.
2. **BUG-03**, then harden client against H-01 without granting Pro on empty Play.
3. **BUG-04** streaming backup architecture (§7.3), then **BUG-11** / **H-02** photo commit/rollback.
4. **P2-BUG-01** (extra-set positions), **BUG-09** / **BUG-08** / **BUG-13**, then **P2-BUG-03** / **P2-BUG-06** timer alarm correctness.
5. **BUG-05** target-weight journey semantics.
6. **BUG-07**, **BUG-06**, **P2-BUG-05** (Free-access restore tighten).
7. **H-03**, **H-04**, **P2-H-02**, **P2-BUG-04** migration hardening.
8. Remaining Phase 1 Medium/Low, **P2-BUG-07**/A-08 docs vs code, then U-items.
9. Product decisions A-01…A-08 (A-01 and A-08 first).

---

## 11. Remaining Coverage Gaps

- End-to-end client+backend run for H-01 (Play empty → confirmLinked → schedule stop).
- Instrumented process-kill for H-03 / H-04 / timer alarm after discard.
- Measured Auto Backup payload size for multi-year synthetic account DBs (P2-U-01).
- Health Connect revocation and duplicate-session fixtures on real API levels.
- Admin Angular mutation concurrency beyond controller read-through.
- Room migrations 1→5 historical edge fixtures (pre-alpha).
- Emulator QA journeys in `app/src/androidTestDebug` (no device used).
- Long-history streaming backup prototype validation (design only in this audit).

---

## Areas Covered in Phase 2

- **A. Account lifecycle:** `StrictSessionStore` (noBackup encrypted session), logout+process restart, `AccountLocalDataEraser`, Founder outbox `removeForUser`, photo dirs per user id, Founder cache retain/drop.
- **B. Timers:** `RestTimerLogic` / `WorkTimerLogic`, completion ledger, RTC alarms, discard cancel paths, clock divergence.
- **C. Statistics / derived data:** `WorkoutSetVolume`, `TrainingStatisticsLogic`, `ExercisePerformanceComparisonLogic` (kg millis rounding, bodyweight omission, period windows) — no new High defect; volume rules are intentionally conservative and shared with achievements.
- **D. Body / photos:** account-scoped directories, Auto Backup exclusion, replace/rollback helpers; BUG-05 not re-run this phase.
- **E. Health Connect / widgets:** availability/permission gating, empty widget on null container, date-change receiver.
- **F. Migrations / Auto Backup:** 24→25 unique index, backup XML allowlists, `StrictBackupAgent` migrate+checkpoint.
- **G. Backend / admin:** `findLinked` re-verified; `ProgramAdminController` lifecycle transitions; `ProDiscoveryGrants` eligibility service; `PlayPurchaseCleanup` 24-month retention; `claim_blocked` mismatch.

---

## Classification Legend Used

- **Confirmed defects:** reproduced or deterministic production path.
- **Highly probable:** strong path, missing only timing/device evidence.
- **Unverified risks:** plausible, not proven.
- **Product decisions:** behavior is consistent with code but needs an explicit rule.
- **Accepted limitations:** intentional platform/product constraints with user impact (e.g. Auto Backup photo omission).
