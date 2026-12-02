# Today and Plan Builder Render Review

Date: 2026-12-01 (Asia/Karachi)  
Candidate: `codex/progress-overview-zeroai` at `3f0c46ad45b74724e3e0b3079aed72ab993fd04e` plus the preserved in-progress merge and staged correctness changes.

This review applies the ZeroAI mobile workflow: keep the approved Night Ledger hierarchy, use truthful labels, preserve existing actions, inspect real Compose renders at the target size and larger text, correct only visible defects, then render again.

## Today

Approved Stitch reference: [Today — Scheduled Workout](https://stitch.google.com/projects/14369859982852578965/screens/01d1c4d10ac44aa895349abb6604754f).

Rendered and inspected the current scheduled Pull hero, readiness explanation with history, readiness baseline explanation, and workout-duration explanation. The photo shows a dumbbell row for the scheduled Pull session. The modals wrap and expose their close action; the baseline state does not invent a readiness score, and duration remains labeled as an estimate.

The Today workout row had a visible duplicate, `Good Good estimate`, because the readiness category was repeated as the explanatory label. The Compose row now shows `Good estimate` once. The isolated QA checkout render passed, then the active release worktree rerendered Today and Plan Builder together: `:app:updateDebugScreenshotTest --tests '*TodayScreenshotTestKt.*' --tests '*PlanBuilderScreenshotTestKt.*'` passed (31 actionable tasks; 8 executed, 4 from cache, 19 up-to-date). `:app:validateDebugScreenshotTest` for the same two suites passed (31 actionable tasks; 1 executed, 30 up-to-date). The updated release-worktree screenshots were visually inspected.

Evidence images in this folder:

- `QA_TodayScheduledPull_12489f4a_0.png`
- `QA_TodayReadinessExplanation_6fa7343b_0.png`
- `QA_TodayReadinessBaselineExplanation_6fa7343b_0.png`
- `QA_TodayWorkoutDurationExplanation_6fa7343b_0.png`

## Plan Builder exercise editor dialogs

Approved screen reference for visual language: [Plan Builder](https://stitch.google.com/projects/14369859982852578965/screens/aec67942f3374fa2b9c623ec891f9a7c). There is no separate Stitch reference for each dialog.

Rendered and inspected Add, Edit, invalid set count, invalid rep range, and Edit at 1.3× font. Both validation states show the corresponding error copy beside the field; the large-text editor keeps all fields and the Save/Cancel actions in the dialog. No additional visual change was warranted.

Evidence images in this folder:

- `QA_PlanBuilderAddExerciseDialogRender_8a9e850a_0.png`
- `QA_PlanBuilderEditExerciseDialogRender_8a9e850a_0.png`
- `QA_PlanBuilderExerciseEditorInvalidSetsRender_8a9e850a_0.png`
- `QA_PlanBuilderExerciseEditorInvalidRepRangeRender_8a9e850a_0.png`
- `QA_PlanBuilderEditExerciseDialogLargeFontRender_6fa7343b_0.png`

## Limits and next checks

This closes render review for the Today readiness/duration states and the Plan Builder Add/Edit dialogs. It does not close the main Plan Builder screen comparison or prove picker selection, save/edit persistence, Back behavior, or TalkBack interaction. No Android device or configured emulator was available; those checks remain manual.
