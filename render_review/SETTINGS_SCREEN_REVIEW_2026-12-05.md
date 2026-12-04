# Settings — supported controls pass

## Method

Applied the ZeroAI mobile workflow using `DESIGN.md`, core playbooks SCREEN-08 (Settings) and SCREEN-07 (Forms / editing), the Compose platform guide, `FORBIDDEN_PATTERNS.md`, the redesign-safety checklist and rendered-review checklist. The approved Stitch screen remains the visual reference. These are Compose PREVIEW fixtures, not captures of the live `SettingsScreen` route.

## Data and jobs inventory (pre-change, 10 items)

1. Screen question: can I review or change my training profile and manage my saved data?
2. Product context: one Apex Fit trainee, typically checking settings infrequently between training sessions on a phone.
3. Profile identity: name and training goal.
4. Nutrition input: automatic or manual calorie target; manual values are constrained to 1,000–6,000 kcal.
5. Personal details: height in centimetres, age in years, and sex used for calorie estimates.
6. Training schedule: weekly session frequency; the current six choices are 1, 2, 3, 4, 5, and 6+.
7. Units and body weight: kg/lb (height remains cm), current weight (read-only here; edited in Progress), and goal weight.
8. Common job: review or change profile values. Name, goal, calorie target, personal details, and weight fields are staged in local editor state and saved together with Save profile or abandoned with Cancel.
9. Save-model defect: weekly sessions call `updateWeeklyWorkouts` immediately and units call `setPreferredUnits` immediately, so Cancel does not discard all supported edits.
10. Data actions: open Privacy Policy and Terms, export unencrypted JSON after a warning, or delete local data after a consequence-confirming dialog.

## Current-version screen plan (approved by user)

- One question: **Can I safely change the supported profile settings and manage my saved data?**
- Order: Profile disclosure rows and their truthful current values; the existing Save profile / Cancel pair; Data actions; destructive local-data deletion at the end.
- One save model: stage weekly sessions and units with the existing profile fields; persist all supported profile fields only after Save; Cancel or Back discards the draft. Keep validation, export warning, privacy/terms destinations, and reset confirmation intact.
- Deliberate omissions: workout reminders and editable protein targets remain out of this version because their data-owner contracts are not defined. Separate height/distance unit controls also remain omitted because the app stores height in centimetres and has no distance preference.
- Product-specific rationale for staging: this is an expandable profile-editing form with validation and a Save/Cancel pair, not a page of independent low-risk switches. A single transaction avoids a false Cancel that leaves some edits persisted. This context-specific choice follows the form playbook and the user's direction; it does not copy the Settings playbook's immediate-change default mechanically.

## ZeroAI evidence and pattern review

- Product/art direction and tokens: `DESIGN.md`'s Night Ledger product, dark palette, row-first grouping, four-tab navigation, truthful states, and existing-functionality rules.
- Retrieval: the bundled SQLite knowledge base was inspected. Applicable retrieved records: BK-LAWSUX-001 (target acquisition; moderate/context-dependent), BK-LAWSUX-002 (choice complexity; strong, with a warning not to over-simplify), BK-LAWSUX-003 (familiar patterns; moderate), and BK-LAWSUX-004 (chunking; moderate, explicitly not a literal seven-item rule). Use them only as supporting guidance; the product brief and user choice remain higher authority.
- The prescribed `kb_query.py` search and installation smoke test were attempted but could not run because Python is not installed/available in this Windows environment. Direct read-only retrieval from the bundled SQLite database succeeded via Node's SQLite module. Do not claim the CLI or install smoke test passed.
- Forbidden-pattern review across FP-001..FP-025: no new grid, glass, gradient, glow, card nesting, decorative icon circles, filler content, fake values, or added top-level navigation. Keep the existing divided rows and one icon family. Re-check 48dp targets, dynamic text, contrast, data honesty, and all capabilities in the final rendered review.

## Current render and Stitch comparison

- Approved project: [APEX FIT Stitch project](https://stitch.google.com/projects/14369859982852578965). Settings reference screenshot file: `11757372088000011307`.
- Current Compose comparison fixture: [SettingsFullScreenNightLedger](/C:/Users/Ayesha/Documents/Codex/apex-progress-continuation/app/src/screenshotTestDebug/reference/com/apexfit/app/ui/screens/ApprovedScreensComparisonScreenshotTestKt/SettingsFullScreenNightLedger_37224418_0.png). It was visually opened beside the Stitch reference.
- Stitch presents a compact row-first list: name, goal, weekly sessions, calorie target, protein target, separate weight/height/distance unit rows, workout reminders, data actions, and destructive data deletion.
- The Compose route has disclosure editors for name, goal, calorie target, personal details, weekly sessions, units, and weight, followed by Save/Cancel and the existing data actions. Its screenshot fixture is hand-composed and cannot stand in for a route render.
- No Settings preference currently stores or exposes a workout-reminder toggle. `UiNutritionEntry` and `SettingsScreen` also expose no protein-target setting; the target is calculated elsewhere. Height remains centimetres and there is no distance-unit setting.
- The visual difference is not only spacing: copying the Stitch controls as-is would create inert or invented settings. The current mixed immediate/staged save behavior also conflicts with the ZeroAI settings rule to use one save model per view.

## Later-version backlog (deferred by user)

- Add a persisted workout-reminder preference after the data owner defines its storage contract, scheduling behavior, and Android notification-permission handling.
- Add a user-facing protein-target setting after the data owner defines whether it is editable or computed, its units and limits, and how manual values interact with recalculation.
- The user has explicitly deferred both controls to a later app version. They are not blockers for the current release pass. Until the contracts exist, omit these rows rather than displaying pretend controls.

## Deferred later-version requirements

- Workout reminder contract: data owner must define persistence, schedule/time-zone behavior, permission state and notification permission handling before a user-facing control is added.
- Protein-target contract: data owner must define editable versus computed ownership, units/range, interaction with nutrition recalculation, and how an override is cleared before a user-facing control is added.
- The user explicitly deferred both controls to a later version. They are not current-release blockers. Keep this note in the Settings screen source and the release checklist.

## Current implementation

- Weekly sessions and units are now local draft values, like the other profile fields. Save writes them with the existing profile preference update; Cancel and Back leave those preferences unchanged.
- The weekly session value is loaded from the saved preference snapshot. Changing units converts the current/goal weight drafts before validation and save.
- Unit choices expose radio-button selected semantics. Cancel and Back are disabled while profile save is in flight. Existing profile validation, save-failure recovery, export warning, Privacy Policy, Terms, local-data deletion warning, and reset flow remain in place.
- No Room schema, training algorithm, nutrition calculation, or new user-facing data contract was added. The future reminder and protein-target requirements remain in the Settings source comment and this review.

## Render critique and correction

Render command: `:app:updateDebugScreenshotTest --tests '*ApprovedScreensComparisonScreenshotTestKt.SettingsFullScreenNightLedger*' --max-workers=1 --no-daemon`.

PREVIEW screenshots use controlled fixture data; they have no system bars and are not the live route:

- `render_review/settings_supported_dark_390x890_preview.png`
- `render_review/settings_supported_dark_360x800_fs1.3_preview.png`

First inspection found two issues: the fixture claimed export was CSV while production exports JSON, and at 360dp / 1.3× text the long `Personal details` label wrapped beside its trailing value, creating an awkward mixed baseline. The source review also found that weekly-session and unit rows persisted before Save.

Corrections: the fixture now says JSON; disclosure rows switch to label-then-value layout whenever system font scale is increased; weekly sessions and units now stay in the draft until the single Save action. Normal-size rows retain the approved trailing-value layout.

Re-render verification: both previews were opened after correction. At 390dp, the Night Ledger list, supported fields, Save/Cancel pair, data links, and destructive action remain intact. At 360dp / 1.3×, disclosure labels and values stack without overlap; content continues below the viewport in the existing scroll container. No placeholder reminder/protein controls or filler were introduced. The previews do not prove live-route navigation, persistence, system insets, keyboard behavior, TalkBack, or measured contrast.

Functionality inventory: all 10 pre-change inventory items remain represented; 0 capabilities were removed. The two immediate-write exceptions were brought into the existing Save/Cancel flow. Deferred Stitch-only controls were not capabilities in the prior app and remain explicitly out of this version.

## Remaining verification

- `SettingsFullScreenNightLedger` is a deterministic Compose PREVIEW, not an Activity capture. No Android device/emulator is available in this pass; live-route scrolling, Back, system bars, IME, touch targets, and TalkBack remain NOT_TESTED.
- The ZeroAI `kb_query.py` search and install smoke test could not run because Python is unavailable. The bundled SQLite knowledge base was queried read-only through Node; applicable IDs and this limitation are listed above.
