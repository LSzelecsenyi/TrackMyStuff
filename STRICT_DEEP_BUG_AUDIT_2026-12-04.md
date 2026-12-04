# Strict: Deep Bug Hunt and Reliability Audit (2026-12-04)

Audited revision: `e35e3e1` ("Stabilize rejected founder enrollment test"). The earlier uncommitted working-tree changes were committed as `a11ff75`, `dfc61d2` and `e35e3e1` at 15:41–15:42. Every test run in this report happened after that, against HEAD.

Scope:
- the Android app (`app/`): Kotlin, Compose, Room v25 and DataStore
- the Spring Boot backend (`backend/`)
- the Angular admin (`admin/`)

No production code, existing test, schema or migration was changed. No real user data or backend service was touched. The reproduction tests written for this audit are stored outside every Gradle source set, in `audit/2026-12-04-repro/` (see [Test Execution](#test-execution)).

---

## Executive Summary

### Reliability assessment

The core workout lifecycle is solid. Several mechanisms protect it:
- a single active session, enforced by the unique `activeLock` index, the repository mutex and a re-check inside the insert transaction
- double-tap guards on start, finish and discard
- transactional plan progression
- all-or-nothing CSV import
- FK-ordered backup restore

The existing suites are large and green: 3,305 tests across app, backend and admin.

The biggest reliability problem is the **entitlement-to-scheduling reconciliation**. It is designed to be irreversible: stops and suspensions are never reopened. Its inputs, however, include values that are temporary or misleading:
- a Founder cache trust window of 24 hours
- a historical Pro gap that is re-found every minute
- a backend that can return the wrong subscription row

The result is permanent, user-visible damage for paying users, and none of it can be undone in the app. Other significant problems:
- backups of long histories cannot be restored
- a back-dated weigh-in can permanently award the "On Target" badge
- a few workout-input paths silently corrupt or discard measurements

### Counts (actual defects only; ambiguous business rules are listed separately)

| Severity | Confirmed (reproduced by test) | Confirmed (deterministic code trace) | Highly probable | Suspected / unverified |
|---|---|---|---|---|
| Critical | 0 | 0 | 0 | 0 |
| High | 5 | 0 | 1 | 0 |
| Medium | 5 | 1 | 3 | 1 |
| Low | 3 | 7 | 5 | 10 |
| **Total** | **13** | **8** | **9** | **11** |

There are also 8 ambiguous business-rule items, listed under A-01…A-08.

### Top five risks

1. **[BUG-02](#bug-02)**: After any verified Pro gap, every reconcile (about once a minute) re-finds that old gap. It then suspends every outstanding planned workout dated after it, including workouts the user creates or moves later while paying.
2. **[BUG-01](#bug-01)**: Founder Lifetime users lose their schedules permanently whenever the 24-hour Founder cache is untrusted at reconcile time. Examples: opening the app offline (a gym basement), the Strict backend being slow or down at startup, or returning to a backgrounded app after more than 24 hours.
3. **[BUG-03](#bug-03)**: After a plan change or resubscription, the backend's `/billing/current` serves the *expired predecessor* token with `entitled=false` for about 5 of every 6 hours. The client can cache that answer, lose Pro and (see [H-01](#h-01)) stop schedules permanently.
4. **[BUG-04](#bug-04)**: Export reports success for archives that restore always rejects. Measured: 996 workouts produce a 20.8 MB `data.json` against the 16 MiB restore cap, so the cap is hit at roughly 800 workouts. The user discovers this only on the new phone.
5. **[BUG-05](#bug-05)**: A back-dated weigh-in entered after a target goal is set becomes the journey's "current" weight and can permanently unlock "On Target" while the user is still far from the target.

The next tier is workout data integrity:
- [BUG-09](#bug-09): adding an extra set discards a measured timed set
- [BUG-08](#bug-08): imperial distance input is stored as raw meters

---

## Verified Bugs

Every entry has a passing reproduction test or a deterministic code trace. A passing reproduction test means the bug is present. For each reproduction, the regression test is that same test with its final assertions inverted to the expected behavior.

### BUG-01: Founder Lifetime schedules are stopped permanently when the 24 h Founder cache trust lapses
<a id="bug-01"></a>
- **Severity:** High. **Confidence:** Confirmed by reproduction test.
- **Feature:** Scheduling × Founder entitlement (areas B and D).
- **Files:**
  - `data/preferences/FounderEntitlementCache.kt`: `TRUST = 24h` (line 185)
  - `domain/entitlement/BackendFounderEntitlement.kt` `trusted()` (lines 27–33)
  - `AppContainer.kt` `currentContinuityHistory()` (lines 1038–1082)
  - `domain/schedule/SchedulingEntitlementReconciliation.kt` `reconcile()` (lines 150–244), `subscriptionUnverified()` (lines 339+)
  - `data/repository/SchedulingEntitlementReconciler.kt` (the class comment at line 26 says "never reopen them")

**Faulty path:**
1. Founder Lifetime Pro exists on the device only as a backend cache trusted for 24 hours. Once that window passes, `trusted()` returns an empty entitlement.
2. The coverage then has `grantsPro = false`, and the continuity history has no open-ended Founder coverage.
3. With no Play snapshot and `refreshFinished = true`, `subscriptionUnverified` returns false, so the boundary becomes `ObservedLoss(now)`.
4. The reconciler writes `stoppedOn` with reason `ENTITLEMENT` and suspends outstanding rows. Nothing reopens them when the backend re-confirms Founder Lifetime a minute later.

**Real-app triggers (code trace):**
- **Cold start offline after more than 24 hours.** `refreshBilling()` sets `subscriptionRefreshFinished` and reconciles (`AppContainer.kt` lines 1018–1024). In `WeightTrackerApplication.kt` (lines 139–145), the Founder cache refresh `refreshAccountAuthorityFromBackend()` only runs after it. A backend transport error or 5xx leaves the stale cache in place (`AccountAuthorityRefresh.kt`).
- **Warm process returning after more than 24 hours in the background.** `MainActivity.onStart` calls `container.onAppForeground()`, which publishes a clock sample immediately (`SystemDateProvider.onForeground`). The collector reconciles (`AppContainer.kt` line 586) before the network refresh launched on the next line can finish.

**Reproduction:** `AuditFounderTrustScheduleStopTest`
1. A Founder Lifetime user with an active weekly schedule is reconciled online. The schedule stays open.
2. Two days later, with the cache untrusted, the activation gets `stoppedOn = 2026-04-07` with reason `ENTITLEMENT`, and the manual row is suspended.
3. Founder Lifetime is then re-confirmed. The schedule stays stopped and the row stays suspended.

**Expected vs actual:**
- Expected: a lapsed trust window means "unknown", which should defer.
- Actual: it is treated as a verified loss and applied permanently.

**Impact:** Every Founder Lifetime user without a Play subscription is exposed. Their active plans end and future planned workouts disappear from the Plan calendar. They can only re-activate the plan by hand. Manual workouts stay suspended, and [BUG-10](#bug-10) shows them as broken ghost rows.

**Minimal correction:**
- Treat an untrusted but last-known Founder Lifetime or temporary-Founder cache as `UNKNOWN` (defer), not `ObservedLoss`.
- Only a backend-confirmed loss should stop schedules: a 401 drop, or an entitlement read with `founderLifetime = false`.
- Also run the startup reconcile after the account-authority refresh attempt.
- Rows already damaged on devices need a one-time repair path.

**Regression test:** the repro with its final assertions inverted (still open after the lapse, or reopened after re-confirmation).

### BUG-02: An old verified Pro gap re-suspends new planned workouts every minute, even while paying
<a id="bug-02"></a>
- **Severity:** High. **Confidence:** Confirmed by reproduction test.
- **Feature:** Scheduling entitlement reconciliation (area B).
- **Files:**
  - `domain/schedule/SchedulingEntitlementReconciliation.kt`:
    - lines 161–171: activations stopped for `ENTITLEMENT` are re-judged from `startsOn` to *now*
    - lines 172–175: any `VERIFIED_GAP` finding takes the gap path
    - lines 267–275: suspends from the *earliest* gap
    - lines 293–311: `suspendOutstanding` does not filter by activation or creation time
  - `AppContainer.kt` line 586: reconciles on every clock sample, about once a minute in the foreground

**Faulty path:**
1. An activation stopped for a past gap keeps being judged over `[startsOn, now)`, so `ProContinuity.between` re-finds the same old gap on every run.
2. `stopForVerifiedGaps` then suspends every outstanding row in the database with `scheduledDate` on or after the old gap date. That includes manual workouts and materialized occurrences of other activations created after Pro returned.
3. This happens even when `coverage.grantsPro` is true.

**Trigger:**
1. A Pro Discovery trial runs Feb 15–Mar 15 while a schedule is active, so the schedule is stopped at Mar 15.
2. The user subscribes on Play on Apr 5, which gives a verified snapshot with `coverageKnown`.
3. Any manual workout they plan, or any occurrence they move, is suspended within about a minute.

**Same-day variant (code trace, not reproduced):** the judgment window starts at `startsOn` 00:00. A grant that ended earlier that same day therefore counts as a verified gap for an activation started today. Example: Welcome Back ends at 09:00, the user subscribes at 14:00 and activates a schedule from today. The new activation is stopped from tomorrow.

**Reproduction:** `AuditVerifiedGapResuspendsNewRowsTest`. The setup is a verified Play subscription active from Apr 5, the trial interval, and a schedule stopped for `ENTITLEMENT` at Mar 15. A manual workout created on Apr 6 for Apr 8 ends up with `entitlementSuspendedOn = 2026-03-15`.

**Expected vs actual:**
- Expected: a gap that has already been applied changes nothing, and rows created while Pro is covered are never suspended.
- Actual: those rows are suspended again on every reconcile.

**Impact:** The main conversion path (trial, lapse, subscribe) leaves paying users unable to keep manual or moved workouts. The rows vanish from the Plan calendar and appear as broken rows in Overview ([BUG-10](#bug-10)). Suspension cannot be undone.

**Minimal correction:**
- Bound the judgment window of a stopped activation to `[startsOn, stoppedOn)`, or skip activations already stopped at or before their gap.
- Limit gap suspensions to rows of the gapped activation whose dates fall in the ineligible period.
- Never suspend while `coverage.grantsPro` covers the row's date.
- Repair rows already suspended this way.

**Regression test:** the repro with the assertion inverted (`entitlementSuspendedOn` stays null). Also test reconciling twice, and test a second activation started after the gap.

### BUG-03: Backend `/billing/current` returns the expired predecessor after a plan replacement
<a id="bug-03"></a>
- **Severity:** High. **Confidence:** Confirmed by reproduction test (Testcontainers Postgres 16).
- **Feature:** Play billing (area G).
- **Files:**
  - `backend/.../billing/JpaPlaySubscriptionRepository.java` `findLinked` (lines 40–47): `findByLinkedUserIdOrderByUpdatedAtDesc(...).findFirst()`
  - `PlaySubscriptionService.java`:
    - `current` (lines 132–139)
    - `dueForReconcile` (lines 515–523): rows that expired in the last 2 days are due every hour, active rows only after 6 hours
    - the commit writes `updated_at = now`

**Faulty path:**
1. The linked row is chosen by "most recently touched", not by entitlement or expiry.
2. After a replacement (upgrade, plan change, resubscribe), the expired predecessor stays linked to the user.
3. The hourly reconcile refreshes it, which makes it the newest row.

**Reproduction:** `AuditLinkedSubscriptionSelectionIT`
1. Verify `old-token` (active).
2. Play then reports `old-token` as expired and `new-token` as active with `linkedPurchaseToken = old-token`.
3. `verify(new-token)` returns verified and entitled, and `current()` returns `new-token`.
4. After `reconcile(now + 1h)`, `current()` returns verified with `old-token` and `entitled = false`.

**Expected vs actual:**
- Expected: `current()` returns the entitled row, or the one with the latest expiry.
- Actual: it returns whichever row was touched last.

**Impact:** For roughly 5 of every 6 hours, for up to 2 days after each replacement, the backend tells a paying user's device "verified, not entitled". See [H-01](#h-01) for the client cascade.

**Minimal correction:**
- Order linked rows by entitlement, then expiry, descending.
- Or exclude rows that have a linked successor.

**Regression test:** the IT with the final assertion inverted.

### BUG-04: Export writes archives that restore always rejects
<a id="bug-04"></a>
- **Severity:** High. **Confidence:** Confirmed by reproduction test.
- **Feature:** Backup and restore (area E).
- **Files:**
  - `data/repository/AppBackupRepository.kt` `exportArchive` (lines 61–98): no limit checks
  - `data/appbackup/AppBackupArchive.kt` `export` (lines 24–41), and `inspect` (lines 71–72), which rejects `data.json` over `MAX_UTF8_BYTES`
  - `AppBackupModels.kt` lines 79–83: 16 MiB JSON, 2,050 entries, 2,000 photos, 512 MiB of photos

**Reproduction:** `AuditBackupExportExceedsRestoreLimitTest`
1. The generated demo history is cloned to 996 workouts.
2. `exportArchive` returns `Written(0)`. The measured `data.json` is 20,771,784 bytes, about 20.9 KB per workout.
3. `restore` on a fresh database returns `Invalid(FileTooLarge)`.

**Trigger:** About 800 workouts. That is roughly 3 years at 5 per week, or sooner with CSV imports of up to 200 workouts per file. About 1,000–1,700 progress photos also exceed the photo caps.

**Expected vs actual:**
- Expected: either a warning at export time, or an archive that restores.
- Actual: export reports "succeeded", and the backup is useless when it is needed. There is no partial restore.

**Impact:** Silent loss of the user's only portable backup, at the moment they switch phones.

**Minimal correction:**
- Enforce the same limits at export and show an error.
- Or make restore stream and parse without the 16 MiB in-memory cap, and drop pretty-printing.

**Regression test:** the repro inverted (the export→restore round trip succeeds, or the export is refused).

### BUG-05: A back-dated weigh-in can permanently unlock "On Target"
<a id="bug-05"></a>
- **Severity:** High (a permanent achievement unlock that is wrong). **Confidence:** Confirmed by reproduction test.
- **Feature:** Target weight goals and achievements (area C).
- **Files:**
  - `data/repository/AchievementRepository.kt`: `weightsForJourney` (lines 261–273) and `targetProgress` (lines 251–259). Journey membership uses `createdAt >= goal.createdAt`, but "current" is the in-journey row with the latest *measurement date*.
  - `WeightRepository.save` stamps `createdAt = now` for any date (lines 36–48).

**Reproduction:** `AuditBackdatedWeighInTargetTest`
1. Log 90.0 kg on Oct 6, then set a target of 80.0 kg.
2. On Oct 7, add a forgotten entry dated Aug 1 at 79.8 kg.
3. `TARGET_WEIGHT_REACHED` is unlocked.

**Expected vs actual:**
- Expected: no change, because the user is still 10 kg away.
- Actual: the "On Target" celebration fires and a lifetime badge is stored. The 79.8 kg sample also keeps the intermediate milestones "crossed".

**Impact:** Wrong lifetime achievement and wrong progress card, with no way to revoke either.

**Minimal correction:**
- Include only measurements whose `date` is on or after the goal's start date.
- Or define "current" as the latest-dated measurement overall.

**Regression test:** the repro inverted.

### BUG-06: Reactivating a stopped schedule after changing its cycle mode runs the old geometry
<a id="bug-06"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Feature:** Planning (area B).
- **Files:**
  - `domain/schedule/ScheduleCycleEditor.kt` `planSave` (lines 212–247): an activated schedule writes its revision effective *tomorrow*
  - `data/repository/ScheduleActivationRepository.kt` `writeActivation` and `applicableRevision` (lines 140–178 and 215–228): activation snapshots the mode and length of the revision effective on `startsOn` (the UI default is today)
  - `domain/schedule/RecurrenceEngine.kt` lines 47–53: placements outside the activation length are skipped silently
  - `data/repository/ScheduleCycleRepository.load` (lines 85–115): the editor uses the open activation's geometry and filters out-of-range slots

**Reproduction:** `AuditReactivationGeometryTest`. Start with a Weekly schedule that was activated once and is now stopped.
1. Saving an A/B draft writes a revision effective 2026-04-07 (tomorrow).
2. The activation preview for today shows `WEEKLY`.
3. Activating creates `WEEKLY` with 7 days.
4. Over 4 weeks, the week-B workout never occurs and the week-A workout runs every week.
5. Reloading the editor shows Weekly without the week-B slot.

**Expected vs actual:**
- Expected: the A/B plan the user just saved runs.
- Actual: the old Weekly geometry runs, and the edit disappears from the editor.

**Impact:** The wrong training plan is followed and the user's cycle edit is effectively lost. Saving again overwrites the pending A/B revision with Weekly.

**Minimal correction:**
- When there is no open activation, write edits effective on the next activation start (for example, today).
- Or let activation adopt a pending revision that is effective within the first cycle.
- Or block activation from today while a pending geometry change exists.

**Regression test:** the repro inverted.

### BUG-07: Archived custom exercises can never be restored, even with Pro
<a id="bug-07"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Feature:** Exercises × Free/Pro (area D).
- **Files:**
  - `data/repository/FreeAccessRepository.kt` lines 192–196: subjects are `custom && !archived`
  - `domain/entitlement/FreeAccess.kt`: line 47 (`customExerciseAccessible`) and lines 108–115
  - `AppContainer.kt` lines 503–511: `mayUpdate`
  - `data/repository/ExerciseRepository.restore` (lines 210–216)
  - `ExerciseListViewModel.restore` only reacts on success

**Reproduction:** `AuditArchivedCustomExerciseRestoreTest`. With `grantsPro = true`, archiving succeeds, `restore` returns false, and the exercise stays archived.

**Expected vs actual:**
- Expected: the exercise is restored.
- Actual: the Restore tap does nothing, and no message is shown.

**Impact:** The only way out is permanent deletion. An exercise with history cannot be deleted either, so it is stuck in the archive.

**Minimal correction:**
- Evaluate restore against a decision that includes the archived row.
- Or skip the `mayUpdate` gate when `grantsPro` is true or the Free limit allows it.

**Regression test:** the repro inverted, plus a Free-under-limit case.

### BUG-08: Imperial distance input that cannot be converted is saved as raw meters
<a id="bug-08"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Feature:** Workout and template input (area A).
- **Files:**
  - `domain/units/WorkoutQuantityInput.kt` `commitMeters` (lines 128–145) returns `displayText` on parse or range failure
  - `ui/units/WeightDraftBinding.kt` lines 173–181 stores it and forces the unit to `METERS`
  - Used by `ActiveWorkoutScreen` and `TemplateEditorScreen`

**Reproduction:** `AuditWorkoutInputAndTimerTest.imperialDistanceThatCannotBeConvertedIsCommittedAsRawMeters`

| Input | Committed value | Notes |
|---|---|---|
| `"10.7"` ft | `"3.261"` m | correct conversion |
| `"10.75"` ft | `"10.75"` m | too many decimals for feet |
| `"1.125"` mi | `"1.125"` m | too many decimals for miles |
| `"63"` mi | `"63"` m | more than 100 km, should be an out-of-range error |

`QuantityParser` then accepts these as valid meters.

**Expected vs actual:**
- Expected: a validation error, or a correct conversion.
- Actual: the wrong distance is saved silently, while the field still shows the typed text.

**Impact:** Corrupted set results. In a template, the wrong value becomes the planned distance for future sessions.

**Minimal correction:** On failure, return an error or "no commit" state instead of the raw text.

**Regression test:** the repro inverted.

### BUG-09: Adding an extra set or exercise, removing one, or undoing a skip discards a measured timed set
<a id="bug-09"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Feature:** Active workout, Pro work timer (area A).
- **Files:** `data/repository/WorkoutSessionRepository.kt`:
  - `clearRestOnSession` (lines 1360–1364) calls `clearedRest()` (lines 1685–1705), which also clears all `work*` fields
  - it is called from `skipSet`, `undoSkip`, `addExtraSet` (line 927), `addExtraExercise`, `removeExtraExercise` and `removeExtraSet`
  - `completeSet` rejects a pending timed set that is not `AWAITING` (lines 754–759)

**Reproduction:** `AuditWorkoutInputAndTimerTest.addingAnExtraSetDiscardsAnAwaitingTimedResult`
1. Start work and let 20 s elapse, then finish early, giving `AWAITING` with 20,000 ms.
2. `addExtraSet` sets `workPhase` and `workElapsedActiveMillis` to null.
3. `completeSet` returns `NotActive`.

**Expected vs actual:**
- Expected: the measured work is kept, as `releaseProTimers` does.
- Actual: the result is gone, and the set shows "Start" again.

**Impact:** The user must redo the plank or run, or skip the set. The buttons involved have no `enabled` guard.

**Minimal correction:** Clear only rest state in these mutations, unless the work timer belongs to a set being removed.

**Regression test:** the repro inverted, plus running and paused variants.

### BUG-10: The Overview day sheet offers entitlement-suspended workouts as startable "Planned" rows
<a id="bug-10"></a>
- **Severity:** Medium. **Confidence:** Confirmed by reproduction test.
- **Feature:** Overview and Dashboard × scheduling (areas B and F).
- **Files:**
  - `data/local/ScheduledWorkoutDao.kt` line 36: `ACTIVE_OCCURRENCE = " sw.cancelledAt IS NULL "` ignores `entitlementSuspendedOn`. `observeOnDate` (lines 93–97) and `observeBetween` (lines 101–105) use it.
  - `ScheduledWorkoutRepository.kt` lines 90 and 120 reject suspended rows.
  - `ui/dashboard/DashboardViewModel.kt` lines 968–969 map `ScheduleSuspended` to `ScheduleTemplateNotFound`.

**Reproduction:** `AuditOverviewDaySheetScheduleRowsTest.suspendedManualWorkoutIsOfferedAsStartablePlannedRowInOverviewDaySheet`
- The Plan calendar shows no rows for the day.
- The Overview day sheet shows the row as `PLANNED` with Start, Reschedule and Remove all enabled.
- Start shows "The workout plan could not be found." and creates no session.
- Reschedule returns `NotFound`, and Remove closes silently.

**Impact:** Broken ghost rows with a misleading error. [BUG-01](#bug-01) and [BUG-02](#bug-02) make this common and permanent.

**Minimal correction:**
- Add `AND sw.entitlementSuspendedOn IS NULL` to the active-occurrence filter.
- Or feed Overview from the scheduling projection.
- Map `ScheduleSuspended` to its own message.

**Regression test:** the repro inverted.

### BUG-11: Failures after the restore commit are reported as a failed restore, and later steps are skipped
<a id="bug-11"></a>
- **Severity:** Medium. **Confidence:** Confirmed by deterministic code trace. The trigger needs a storage failure, for example a full disk.
- **Feature:** Restore (area E).
- **Files:** `AppBackupRepository.kt`:
  - `restoreArchive` (lines 176–208): the database is replaced at lines 177–180, then `finishPhotoSwap` failure returns `Invalid(RestoreFailed "photos")` at lines 192–200
  - `finishPhotoSwap` (lines 211–224)

**Faulty path:**
1. The database is already replaced.
2. If the photo swap throws (copies, not renames, so peak storage is old + staged + new), the user sees "restore failed".
3. Theme, units, body model and weight-step settings are not applied, and `notifyRestored()` is skipped. That skips the Free-access refresh, the scheduling reconcile and the achievements reconcile.

**Impact:** The user believes the restore failed, but their data was already replaced. Settings from the backup never arrive.

**Minimal correction:**
- After the commit, report "restored, photos pending" and always run the remaining steps.
- Rename instead of copy where possible.

**Regression test:** inject a `ProgressPhotoStore` whose `copyFrom` fails. Assert that settings are applied, `onAfterRestore` runs, and the result is not "failed".

### BUG-12: Overview offers Reschedule for moved recurring occurrences, and it always fails
<a id="bug-12"></a>
- **Severity:** Low. **Confidence:** Confirmed by reproduction test.
- **Files:**
  - `ScheduledWorkoutRepository.kt` line 93 rejects rows with `activationId`, `slotId` or `nominalDate`
  - `DashboardViewModel.kt` around line 801 maps that to `ScheduleTemplateNotFound`

**Reproduction:** `AuditOverviewDaySheetScheduleRowsTest.movedRecurringOccurrenceInOverviewDaySheetCannotBeRescheduledThere`
1. Move Thursday's recurring occurrence to Friday.
2. The Friday day sheet shows the row with Reschedule available.
3. Confirming Saturday gives the error "plan could not be found", and the row stays on Friday.

**Minimal correction:** Route recurring rows to `ScheduleOccurrenceRepository.moveRecurring`, or hide Reschedule for them.

**Regression test:** the repro inverted.

### BUG-13: `undoSkip` on a timed set pre-fills the planned reps as achieved
<a id="bug-13"></a>
- **Severity:** Low. **Confidence:** Confirmed by reproduction test.
- **Files:** `WorkoutSessionRepository.kt` `undoSkip` (lines 866–875) sets `actualReps = plannedMinReps` with no timed check. `start` (line 671) and `addExtraSet` (line 914) use `if (timed) null`.
- **Reproduction:** `AuditWorkoutInputAndTimerTest.undoSkipOnATimedSetPrefillsPlannedRepsAsAchieved`. A fresh timed set has `actualReps = null`; after skip and undo it has 8.
- **Impact:** Confirming the timer saves reps that were never performed.
- **Minimal correction:** `actualReps = if (timed) null else set.plannedMinReps`.
- **Regression test:** the repro inverted.

### BUG-14: Double-tapping Save on a new-date weigh-in can crash on the UNIQUE date index
<a id="bug-14"></a>
- **Severity:** Low. **Confidence:** The repository race is confirmed by reproduction; the UI trigger depends on timing.
- **Files:**
  - `WeightRepository.save` (lines 36–60): check-then-insert outside any lock or transaction
  - `HistoryViewModel.saveEditor` and `DashboardViewModel.saveEditor`/`saveOnboardingWeight`: no in-flight guard
  - `MeasurementEditorSheet`: the Save button is always enabled
- **Reproduction:** `AuditWeightSaveRaceTest`. Two concurrent `save(sameNewDate)` calls threw `SQLiteConstraintException` in 39 of 40 attempts.
- **Impact:** The exception is uncaught in `viewModelScope`, so the app crashes. No data is lost.
- **Minimal correction:**
  - Upsert, or catch the constraint error and update instead.
  - Add a saving flag that disables the button.
- **Regression test:** the repro inverted (both calls succeed and one row exists).

### BUG-15: Streak-tier progress shows the best-ever streak instead of the current one
<a id="bug-15"></a>
- **Severity:** Low. **Confidence:** Confirmed by code trace. That this is unintended is supported by the name of the existing test `progressUsesTheCurrentStreakAndEarnedTiersStayEarned`.
- **Files:** `domain/achievements/AchievementBoard.kt` line 239: `val streak = bestStreak`. It drives progress at lines 256–259, and `currentStreak` is never read.
- **Trigger:** best = 7 weeks, current = 0. The 8-week tier shows "7 / 8" (87.5%), and "almost there" and the home card recommend it.
- **Minimal correction:** Use `currentStreak` for not-yet-earned progress, and keep `bestStreak` for `requirementMet`.
- **Regression test:** `assemble(currentStreak = 0, bestStreak = 7)` should give progress 0 for `WEEKLY_GOAL_STREAK_8`.

### BUG-16: The Pro celebration tie-break picks the lower tier, contrary to its own comment
<a id="bug-16"></a>
- **Severity:** Low. **Confidence:** Confirmed by code trace.
- **Files:** `domain/achievements/AchievementReconciler.kt` lines 198–200 use `maxWithOrNull(compareBy { unlockedAt }.thenByDescending { rank })`. The comment at line 281 says "A tie prefers the higher threshold". The journey tie-break at line 148 correctly uses `thenBy`.
- **Trigger:** One workout crosses PR Hunter 10 and Exercise Mastery 100. PR Hunter 10 is shown, and Mastery 100 is silently marked as celebrated.
- **Minimal correction:** `thenBy`.
- **Regression test:** two Pro qualifications with equal `unlockedAt`. The higher rank should be the one featured.

### BUG-17: Streak unlock dates are stored as UTC midnight and display as the previous day west of UTC
<a id="bug-17"></a>
- **Severity:** Low. **Confidence:** Confirmed by code trace.
- **Files:** `domain/achievements/WeeklyGoalStreakEvaluator.kt` lines 39–50 compute `crossedOn.atStartOfDay(ZoneOffset.UTC)`. The UI renders it in the device zone.
- **Trigger:** A New York user crosses the streak on Monday, Mar 2. The badge reads "Unlocked on Mar 1" instead of "Earned today".
- **Impact:** None in the primary UTC+1/+2 market, where UTC midnight is the same local day.
- **Minimal correction:** Store a local-zone instant, or render the stored date as a `LocalDate` in UTC.
- **Regression test:** an `America/New_York` zone rendering test.

### BUG-18: Floating-point kilogram arithmetic makes weight milestones misfire at exact boundaries
<a id="bug-18"></a>
- **Severity:** Low. **Confidence:** Confirmed by IEEE-754 arithmetic (`66.9 − 61.9 = 5.000000000000007`).
- **Files:** `domain/achievements/TargetWeightProgressEvaluator.kt` lines 90–104 (double subtraction) and lines 136–146 (strict `>` and `<=`).
- **Triggers:**
  - A journey of exactly 5.0 kg (66.9 → 61.9) wrongly includes "5 kg to go".
  - A remaining distance of exactly 5.0 kg does not fire it.
- **Minimal correction:** Compare in integer tenths of a kilogram, or in `BigDecimal`.
- **Regression test:** baseline 66.9 and target 61.9 should not produce `REMAINING_5`.

### BUG-19: Restoring a large non-ZIP file reads it fully into memory before the size check
<a id="bug-19"></a>
- **Severity:** Low. **Confidence:** Confirmed by code trace.
- **Files:** `AppBackupRepository.restore`: `buffered.readBytes()` at line 120 comes before the 16 MiB check at line 121.
- **Impact:** Picking a very large non-ZIP file throws `OutOfMemoryError`, which is not an `Exception`, so the app crashes. No data is damaged.
- **Minimal correction:** Read with a cap (`readCapped`).
- **Regression test:** a lazily generated stream larger than 16 MiB should return `FileTooLarge`.

### BUG-20: Account deletion leaves the photo restore staging folder and marker behind
<a id="bug-20"></a>
- **Severity:** Low (privacy). **Confidence:** Confirmed by code trace.
- **Files:** `data/account/AccountLocalDataEraser.erase` (lines 40–52) deletes `progress_photos_<id>`. It does not delete `progress_photos_<id>_restore_staging` or `_restore_marker.json` (`ProgressPhotoStore.kt` lines 44–52).
- **Trigger:** A restore whose photo swap is still pending (see [BUG-11](#bug-11) and [H-02](#h-02)) leaves copies of the photos that survive account deletion.
- **Minimal correction:** Also delete the staging folder and the marker file.
- **Regression test:** an eraser test with both present.

### BUG-21: A hand-edited backup bypasses Free plan and custom-exercise limits
<a id="bug-21"></a>
- **Severity:** Low (business; requires a crafted file). **Confidence:** Confirmed by code trace.
- **Files:**
  - `AppBackupJson.parseFreeAccess` (around lines 1586–1641)
  - `AppBackupDao.replaceAll` (lines 429–437) inserts `free_access` verbatim, and the validator has no rules for it
  - `FreeAccess.kt` lines 108–115: `NotRequired` grants every plan, and `catalogCaptured = false` grants every exercise
- **Trigger:** Edit `data.json` to `phase: "NotRequired"`, `lastKnownPro: false`, `catalogCaptured: false`, then restore without Pro.
- **Impact:** All plans and custom exercises stay usable. There is no signature or MAC on the archive. Pro itself cannot be granted this way.
- **Minimal correction:** On restore without Pro, recompute the phase from counts (`Required` when over the limits) instead of trusting the file.
- **Regression test:** crafted JSON with 10 plans restores into the `Required` phase.

---

## Highly Probable Bugs

These are traced end to end but not executed, usually because they depend on timing or need a process kill.

### H-01: Client cascade of BUG-03: Pro is lost and schedules are stopped
<a id="h-01"></a>
- **Severity:** High. **Confidence:** Highly probable (traced, not executed).
- **Files:**
  - `data/billing/BillingCoordinator.kt`: `refreshLocked` (lines 138–155) calls `confirmLinked` (lines 157–176) when Play returns no active purchases. `confirmLinked` saves any `Verified` answer, and `cachedPlayStillValid` (lines 178–182) then stops all later confirmations.
  - `PlayBillingGateway` returns an empty purchase list on any error, or when the service is not connected.

**Path:**
1. During the [BUG-03](#bug-03) window, Play returns nothing, for example because of a transient billing error or a device account that is not the purchaser.
2. The client saves `entitled = false` for the old token.
3. Pro stays lost until a later full refresh happens to get the new token back from Play.
4. Meanwhile `refreshBilling()` reconciles with `hasSnapshot = true`, `entitled = false`, which stops schedules permanently (as in [BUG-01](#bug-01)).

**Fix:** Fix [BUG-03](#bug-03). On the client, don't let a verified negative for a different token overwrite a still-valid entitled cache.

### H-02: Startup photo recovery can race a restore the user starts and delete staged photos
<a id="h-02"></a>
- **Severity:** Medium. **Confidence:** Highly probable (timing-dependent).
- **Files:**
  - `WeightTrackerApplication.kt` lines 138–146: recovery runs after up to five network calls, each with a timeout of up to 20 s
  - `AppBackupRepository.recoverInterruptedPhotoRestore` (lines 130–154): with no marker it calls `stagingDirectory().deleteRecursively()`. There is no lock shared with `restoreArchive`.
  - `AppBackupArchive.inspect` only compares photo names in memory

**Trigger:** On a new phone with a slow network, the user restores right after signing in. The database is replaced, the photo swap fails, and the user gets "photos" errors. Photo rows point at missing files.

**Fix:** A shared mutex, or skip recovery while a restore is in progress.

### H-03: Killing the app mid-way through moving the account database locks the account permanently
<a id="h-03"></a>
- **Severity:** Medium (narrow exposure). **Confidence:** Highly probable.
- **Files:**
  - `data/local/AccountDatabaseMigrator.kt`: the rename at line 140, the full `integrity_check` at line 154, the marker write at line 161, and the permanent throw at lines 76–81
  - It runs on the main thread in `Application.onCreate` (`WeightTrackerApplication.kt` line 116)

**Trigger:** A process kill (for example an ANR "Close app" during the integrity check) between the rename and the marker write. Every later launch shows `MigrationFailed`.

**Exposure:** Only builds that have a legacy-location account database.

**Fix:** A destination without a marker was never opened by Room. If the source is intact, delete the destination and retry.

### H-04: The Founder workout outbox is a non-durable post-commit side effect, and deleted workouts are still sent
<a id="h-04"></a>
- **Severity:** Medium. **Confidence:** Highly probable.
- **Files:**
  - `WorkoutSessionRepository.finish` (lines 1072–1090): the commit comes first, then `onNativeWorkoutCompleted` and the enqueue, with exceptions swallowed
  - `AppContainer.kt` lines 543–549
  - `FounderWorkoutSync.kt` lines 43–98
  - `deleteWorkout` (lines 1042–1067) never touches the outbox

**Triggers:**
- A process death or DataStore error between the commit and the enqueue loses the qualifying workout for good, because no backfill exists.
- A workout finished offline and then deleted is still submitted.

**Fix:** Write a durable outbox row in the finish transaction, or reconcile on startup. Remove pending events when a workout is deleted.

### H-05: The Founder outbox drops events permanently on any 4xx other than 401
- **Severity:** Low. **Confidence:** Highly probable.
- **Files:** `data/auth/OkHttpStrictBackendApi.kt` lines 180–184 map every 4xx to `Rejected`. `FounderWorkoutSync.kt` line 90 then removes the event.
- **Trigger:** A proxy returns 408, 413 or 429, or the backend returns 400 for a completion time more than 36 hours in the future (a fast device clock).
- **Fix:** Retry 408 and 429. Only treat validation errors that are known to be permanent as terminal.

### H-06: RTDN messages are marked processed before the work succeeds
- **Severity:** Low. **Confidence:** Highly probable.
- **Files:** `PlaySubscriptionService.java` lines 151–160 call `rememberMessage` first. `BillingController.rtdn` (lines 111–118) returns 204 even on a Play `UNAVAILABLE` outcome. A redelivery after a 500 is then dropped as `DUPLICATE`.
- **Impact:** Rows recover through reconcile within 6–7 hours. A token that was never stored recovers only when the client verifies again.
- **Fix:** Remember the message after a successful apply, or return 5xx on `UNAVAILABLE`.

### H-07: Held celebration keys are never released, so a re-earned workout-count badge stays hidden
- **Severity:** Low. **Confidence:** Highly probable.
- **Files:** `ui/achievements/AchievementsViewModel.kt` lines 46–49 and 88–92 (the set only grows). `WeightTrackerNavHost.kt` lines 1854–1858 filter by it.
- **Trigger:**
  1. `WORKOUTS_5` is shown on the completion screen.
  2. The user deletes a workout, so the badge is revoked.
  3. A CSV import re-awards it.
  4. The global dialog suppresses it until the process restarts.
- **Fix:** Release keys once they are acknowledged.

### H-08: The main thread can block on the session mutex after finishing
- **Severity:** Low (jank). **Confidence:** Highly probable.
- **Files:**
  - `ActiveWorkoutViewModel.flushDirtyDrafts` (lines 565–576) uses `runBlocking` on ON_STOP
  - `finish()` holds the mutex while the full-history achievements reconcile runs (around line 1090)
- **Trigger:** Type into a set, then finish with "skip remaining". The UI thread waits for the reconcile.
- **Fix:** Clear `dirtyIds` when the session is no longer in progress, and avoid `runBlocking`.

### H-09: The legacy-restore Free-access flag almost never takes effect
- **Severity:** Low (stricter, not a bypass). **Confidence:** Highly probable.
- **Files:** `AppContainer.kt` lines 523–539 and `FreeAccessRepository.kt` line 67. The observer refresh runs on commit, before `refresh(legacyRestoreWithoutSelection = true)`, so `previous != null` and the flag is ignored.
- **Impact:** A Free user restoring an old backup lands in `Required` instead of having the oldest plans picked automatically.

---

## Unverified Risks

### Suspected defects (not counted as verified)

- **U-01 (Low): `addExtraSet` position collision.** Line 907 uses `position = existing.size`, while `addExtraExercise` uses max + 1. `removeExtraSet` reindexes outside a transaction (lines 1018–1040). Any gap in positions, for example after a process death mid-reindex, makes the next add hit the unique `(sessionExerciseId, position)` index. The exception is uncaught in `viewModelScope`.
- **U-02 (Low/Medium): Backup restore takes no session mutex and has no active-workout guard.** `beforeDestructiveRestore` is not wired in `AppContainer`. A restore can replace a session that an active workout screen is still writing to.
- **U-03 (Low): `WorkoutTemplateRepository.deletePermanently` (lines 239–254) is not transactional.** It runs `cancelUnlinkedFrom` and then `deleteTemplate`. If a session starts from the template between the reference check and the delete, the scheduled rows are already cancelled and the delete throws.
- **U-04 (Low): A reconcile with no trigger can race the workout-triggered achievements reconcile.** That can consume the workout's live Performance, Pro or Hidden Gem celebrations silently (`AchievementReconciler` lines 169–217, `WeightTrackerApplication` lines 148–150).
- **U-05 (Low): Launch-time integrity check.** A full `integrity_check` runs on the live database on every launch, on the main thread (`AccountDatabaseMigrator` lines 60–66). Any reported problem locks the user out, with no export path.
- **U-06 (Low): CSV re-import duplicates.** The import fingerprint includes the body weight looked up from the log and the catalog names and muscles. Editing those changes the fingerprint, so a re-import creates duplicates.
- **U-07 (Low): Catalog duplicates after a rename.** `CatalogKeyClaims.sanitize` demotes rows whose `StarterCatalog` name changed, and the reconcile then inserts a duplicate official row. No rename has happened yet.
- **U-08 (Low): Stale "rest done" notification.** `RestTimerAlarmReceiver` does not re-check the database, so the notification can fire after the workout was discarded.
- **U-09 (Low): Clock changes during a workout.** `startedAt`, `finishedAt` and `completedAt` use the wall clock. Durations are clamped at 0, but the Founder `durationSeconds` can be wrong.
- **U-10 (Low, inherent): Offline caches trust the wall clock.** There is no lower bound on `now` (`BackendFounderEntitlement.trusted`, `cachedPlayStillValid`). Rolling the clock back while offline extends Pro.
- **U-11 (Low): Scheduling items reported by a scheduling investigator and not re-verified here:**
  - the Workout hub picker hides a plan that has a suspended legacy row today
  - the picker can list recurring occurrences twice
  - past dates are accepted when scheduling
  - the Overview path bypasses Plan rules (starting past missed rows, removing under Free)
  - while Pro, any UNKNOWN continuity finding defers the reconcile, so the stored ledger horizon can go stale. A later loss with no known end could then stop new activations at their `startsOn`.
  - stored future rows are not rewritten by cycle edits (`ScheduleCycleRepository`), so moving or removing a slot can leave the same slot twice in one week, or a removed slot still planned

### Ambiguous business rules (not defects until the product decides)

- **A-01: A workout with zero completed sets can be saved as COMPLETED.** Finishing with "skip remaining" (`WorkoutSessionDao.finishActiveSession` lines 407–456) counts toward weekly goals, streaks, Founder qualification and achievements. The CSV importer rejects exactly this case (`WorkoutImportValidator` lines 140–147, `NoCompletedSets`).
- **A-02: Older backups delete target-weight goals and schedule definitions but keep progress photos.** `AppBackupDao.replaceAll` deletes goals and schedules unconditionally (lines 325 and 330–336), but only re-inserts them when the backup's schema carries them (lines 371 and 426). Photos are guarded on both sides (lines 409–414).
- **A-03: Moved occurrences survive deactivation.** `cancelOutstandingFrom` uses `COALESCE(nominalDate, scheduledDate)` (`SchedulingDao` lines 88–103), and the projection uses the same nominal-date rule (`SchedulingProjection` lines 161–176). An occurrence moved past the stop date survives the stop and can count as missed. This is consistent with the code but may surprise users.
- **A-04: Occurrences of deleted or archived templates count as missed.** They stay in the projection and count as missed (`SchedulingAdherence` lines 125–144). Replace and skip are still available in the Plan calendar.
- **A-05: Deleted workouts still count toward Founder qualification.** See also [H-04](#h-04).
- **A-06: Ramp-up sets create multiple PR Hunter events within one workout.** Tests assert this deliberately.
- **A-07: `draftPayload` is not exported.** Unsaved set drafts in an in-progress workout are lost when it is restored from backup.
- **A-08: Account deletion clears `claim_blocked`.** `JdbcAccountDeletionStore.detachSubscriptions` (lines 62–72) does this, but `V13__account_deletion.sql` and `docs/play-release-readiness.md` (lines 299 and 309) say the flag is set. The tests assert `FALSE`, so either the docs or the code needs to change.

---

## Test Execution

All runs used HEAD `e35e3e1`. Logs were kept locally in `%TEMP%\strict-audit\`.

### Existing suites (unmodified)

| Suite | Command | Result |
|---|---|---|
| App debug unit tests | `gradlew.bat :app:testDebugUnitTest --rerun` | 364 suites, 2,980 tests, 0 failures, 0 errors, 1 skipped (about 2 min 8 s) |
| App release unit tests | `gradlew.bat :app:testReleaseUnitTest --rerun` | 7 tests, 0 failures (testRelease source set only) |
| Backend | `backend\gradlew.bat test --rerun` (Testcontainers, Docker 29.1.3) | 41 suites, 262 tests, 0 failures, 0 errors (1 min 29 s) |
| Admin | `admin> npm test` (vitest) | 10 files, 56 tests, 0 failures |

The first backend and release runs were Gradle `UP-TO-DATE` and executed nothing, so they were rerun with `--rerun`.

### Audit reproduction tests

These are stored in `audit/2026-12-04-repro/`, outside all source sets, so the project's suites are unchanged. A passing test means the bug is present.

To rerun:
1. Copy `audit/2026-12-04-repro/app/src/test/java/app/mymusclemap/audit/` to `app/src/test/java/app/mymusclemap/audit/`.
2. Run `gradlew.bat :app:testDebugUnitTest --tests "app.mymusclemap.audit.*"`.
3. For the backend, copy the IT into `backend/src/test/java/eu/strictworkout/billing/` and run `gradlew.bat test --tests "eu.strictworkout.billing.AuditLinkedSubscriptionSelectionIT" --rerun` from `backend/`.
4. Remove the copies afterwards.

Final combined run: 12 app tests in 9 classes passed, and 1 backend IT passed.

| Test class | Proves |
|---|---|
| `AuditFounderTrustScheduleStopTest` | BUG-01 |
| `AuditVerifiedGapResuspendsNewRowsTest` | BUG-02 |
| `AuditLinkedSubscriptionSelectionIT` (backend) | BUG-03 |
| `AuditBackupExportExceedsRestoreLimitTest` | BUG-04 (prints the measured `data.json` size) |
| `AuditBackdatedWeighInTargetTest` | BUG-05 |
| `AuditReactivationGeometryTest` | BUG-06 |
| `AuditArchivedCustomExerciseRestoreTest` | BUG-07 |
| `AuditWorkoutInputAndTimerTest` (3 tests) | BUG-08, BUG-09, BUG-13 |
| `AuditOverviewDaySheetScheduleRowsTest` (2 tests) | BUG-10, BUG-12 |
| `AuditWeightSaveRaceTest` | BUG-14 |

---

## Test Coverage Gaps

These gaps are what allowed the verified bugs above to ship:

- **Scheduling reconciliation:**
  - no test reconciles more than once after a verified gap
  - no test checks rows created after Pro returned
  - no test covers an untrusted Founder cache with no Play snapshot (BUG-01, BUG-02)
- **Backend `findLinked`** is never tested with more than one linked row, or after a reconcile touches the predecessor (BUG-03).
- **Backup** has no export→restore round trip near the size, entry or photo limits (BUG-04), and no fault injection after the database commit (BUG-11).
- **Target weight:** no test saves a back-dated measurement after the goal is created (BUG-05).
- **Cycle editor and activation:** no test changes the mode of a stopped schedule and then reactivates it (BUG-06).
- **Exercise restore:** the only test uses the default `mayUpdate = { true }`, so the real `AppContainer` wiring is never exercised (BUG-07).
- **Distance input:** only valid imperial input is tested (`UnitSystemTest` lines 82–83) (BUG-08).
- **Work timer:** no test checks work state across skip, undo, add-extra or remove-extra (BUG-09). The timed undo-skip prefill is untested (BUG-13).
- **Overview day sheet:** no test uses suspended or materialized recurring rows (BUG-10, BUG-12).
- **Achievements:**
  - streak progress tests use the default `bestStreak = currentStreak` (BUG-15)
  - the Pro celebration tie-break is untested (BUG-16)
  - no test renders in a non-European zone (BUG-17)
  - no test covers kilogram boundaries at exponent edges (BUG-18)
- **Concurrency:** no repository test covers concurrent weight saves (BUG-14), and no test covers restore versus startup photo recovery (H-02).
- **Process death:** no test covers the window between the account-database rename and the marker (H-03), or between the finish commit and the outbox enqueue (H-04).

---

## Recommended Fix Order

1. **[BUG-02](#bug-02), [BUG-01](#bug-01), then [BUG-10](#bug-10).** These cause permanent damage for paying users, and it recurs about once a minute. Fix the reconciliation first, then ship a one-time repair that un-suspends rows and reopens activations wrongly stopped for `ENTITLEMENT`. Then filter suspended rows out of Overview.
2. **[BUG-03](#bug-03) and [H-01](#h-01).** Fix the backend row selection, then harden `confirmLinked` on the client.
3. **[BUG-04](#bug-04) and [BUG-11](#bug-11).** Make backups trustworthy: enforce or remove the limits consistently, and stop reporting failure after the commit.
4. **[BUG-09](#bug-09), [BUG-08](#bug-08), then [BUG-13](#bug-13).** Workout measurement integrity.
5. **[BUG-05](#bug-05).** Wrong permanent achievement. Decide whether to revoke badges that were already awarded wrongly.
6. **[BUG-07](#bug-07) and [BUG-06](#bug-06).** User-visible dead ends in exercise restore and plan editing.
7. **[H-02](#h-02), [H-03](#h-03) and [H-04](#h-04).** Process-death and race hardening.
8. **[BUG-12](#bug-12), [BUG-14](#bug-14), [BUG-15](#bug-15)–[BUG-21](#bug-21), [H-05](#h-05)–[H-09](#h-09), then the U-items.**
9. **Product decisions on A-01 to A-08.** A-01 (zero-set COMPLETED workouts) and A-08 (`claim_blocked` docs) first.

---

## Areas Audited

- **Pass 1 (architecture):** `AppContainer` wiring, Application and MainActivity startup order, the Room v25 schema, indices and FKs, the DataStore caches, the billing, Founder and entitlement composition, and the backend billing, Founder, entitlement and account modules.
- **Pass 2 (business logic):**
  - **A: workout lifecycle.** Start, complete, skip, undo, extras, finish, abandon, delete, the rest and work timers, quantity parsing and unit conversion.
  - **B: scheduling.** Recurrence engine, projection, materialization, move, replace and skip, activation and deactivation, the cycle editor, adherence, and the entitlement reconciliation and continuity.
  - **C: achievements.** The reconciler, streaks, weekly goals, target weight, PRs, Mastery and Volume, celebrations and the badge wall.
  - **D: entitlement.** Free/Pro/Founder: resolver, Free access, exercise and plan gating, the Founder cache, Pro Discovery and Welcome Back.
  - **E: backup and data.** Backup export and restore, the archive, validation, migrations, CSV import, account database migration and account deletion.
  - **F: UI state.** Dashboard and Overview day sheet, Plan calendar, History and Dashboard weight editors, achievements view model.
  - **G: backend.** Play billing (verify, current, RTDN, reconcile), account deletion, Founder enrollment and review, promotions, security chains, and admin auth and interceptor.
- **Pass 3 (lifecycle, concurrency, boundaries):** mutexes and transactions, double-taps, process death windows, post-commit side effects, clock and zone handling, floating-point boundaries and size limits.
- **Pass 4 (tests and verification):** all four suites run green, plus 13 targeted reproduction tests.

## Areas Not Yet Audited

- Rest and work timer internals (`RestTimerLogic`, `WorkTimerLogic`, the completion ledger) and the active-workout notification projection.
- Health Connect import and its stale-data behavior; widgets.
- In depth: `FounderProgramCoordinator`, `FounderJoinCoordinator`, `BackendFounderSnapshot` parsing, `StrictSessionStore` and `StrictAuthRepository` (logout cleanup).
- Backend `ProgramAdminController` lifecycle, the `ProDiscoveryGrants` eligibility rules, `SubscriptionCoverage` and `PlayPurchaseCleanup`. Admin feature components beyond auth, routes and API clients.
- Room migrations 1→5 (pre-alpha only), and whether real v24 data could violate the unique indexes added in 24→25.
- `ExercisePerformanceComparisonLogic` and pound-to-kilogram precision in PR equality.
- The 25 MB Auto Backup quota for very large account databases.
- Instrumented and emulator QA journeys in `app/src/androidTestDebug`: not run, because no device or emulator was used.
- Reproductions not attempted for [H-01](#h-01) (needs an end-to-end client and backend run), [H-02](#h-02) and [H-03](#h-03) (need timing or a process kill), and the two real-app trigger paths described in [BUG-01](#bug-01) (need `AppContainer`-level instrumentation).
