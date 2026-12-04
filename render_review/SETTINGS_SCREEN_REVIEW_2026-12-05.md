# Settings — pre-implementation review

## Method

Applied ZeroAI's app-screen workflow: identify the screen's question and real data/actions, inspect the approved visual reference and Compose image, read the production source for behavior that must survive, and check the 390dp phone composition. This is a native Compose screen, so the website-only `inspect.mjs` browser gate does not apply. The available Compose Settings image is a manually composed comparison fixture, not a capture of the live `SettingsScreen` route; no pixel-level production comparison or final score is claimed.

## Data and jobs inventory (10 lines)

1. Screen question: can I review or change my training profile and manage my saved data?
2. Product context: one Apex Fit trainee, typically checking settings infrequently between training sessions on a phone.
3. Profile identity: name and training goal.
4. Nutrition input: automatic or manual calorie target; manual values are constrained to 1,000–6,000 kcal.
5. Personal details: height in centimetres, age in years, and sex used for calorie estimates.
6. Training schedule: weekly session frequency; the current six choices are 1, 2, 3, 4, 5, and 6+.
7. Units and body weight: kg/lb (height remains cm), current weight (read-only here; edited in Progress), and goal weight.
8. Common job: review or change profile values. Most values are staged in local editor state and saved together with Save profile or abandoned with Cancel.
9. Exceptions to that save model: weekly sessions call `updateWeeklyWorkouts` immediately, and units call `setPreferredUnits` immediately.
10. Data actions: open Privacy Policy and Terms, export unencrypted JSON after a warning, or delete local data after a consequence-confirming dialog.

## Current render and Stitch comparison

- Approved project: [APEX FIT Stitch project](https://stitch.google.com/projects/14369859982852578965). Settings reference screenshot file: `11757372088000011307`.
- Current Compose comparison fixture: [SettingsFullScreenNightLedger](/C:/Users/Ayesha/Documents/Codex/apex-progress-continuation/app/src/screenshotTestDebug/reference/com/apexfit/app/ui/screens/ApprovedScreensComparisonScreenshotTestKt/SettingsFullScreenNightLedger_37224418_0.png). It was visually opened beside the Stitch reference.
- Stitch presents a compact row-first list: name, goal, weekly sessions, calorie target, protein target, separate weight/height/distance unit rows, workout reminders, data actions, and destructive data deletion.
- The Compose route has disclosure editors for name, goal, calorie target, personal details, weekly sessions, units, and weight, followed by Save/Cancel and the existing data actions. Its screenshot fixture is hand-composed and cannot stand in for a route render.
- No Settings preference currently stores or exposes a workout-reminder toggle. `UiNutritionEntry` and `SettingsScreen` also expose no protein-target setting; the target is calculated elsewhere. Height remains centimetres and there is no distance-unit setting.
- The visual difference is not only spacing: copying the Stitch controls as-is would create inert or invented settings. The current mixed immediate/staged save behavior also conflicts with the ZeroAI settings rule to use one save model per view.

## Required future work (deferred, not optional)

- Add a persisted workout-reminder preference after the data owner defines its storage contract, scheduling behavior, and Android notification-permission handling.
- Add a user-facing protein-target setting after the data owner defines whether it is editable or computed, its units and limits, and how manual values interact with recalculation.
- Both controls are required before Settings can fully match the approved Stitch screen or be marked complete. Until the contracts exist, omit these rows rather than displaying pretend controls.

## Decision before Android implementation

No Settings behavior or layout has been changed in this review. Before implementation, render the actual production route and approve a version that uses only the supported fields/actions. Keep the existing Privacy Policy, JSON export warning, Terms, local-data deletion confirmation, and profile data intact. Do not add a fake notification switch or editable protein target without an owner-reviewed data contract.

Recommended interaction decision for review: keep one explicit Save/Cancel model and stage weekly-session and unit edits with the other profile fields. This would remove the current mixed-save surprise while continuing to call the existing save/update functions. Confirm this timing before changing the Settings flow.
