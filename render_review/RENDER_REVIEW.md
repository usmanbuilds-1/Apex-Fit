# Progress overview render review

Reference: [APEX FIT in Stitch](https://stitch.google.com/projects/13787104536198390534/screens/fab98d245b614456a6f0eefca02fdd4e). See [the route and data inventory](REDESIGN_INVENTORY.md).

## First Android Compose render

Inspected 390 × 844 previews for two dated weigh-ins, three dated weigh-ins, empty history, loading, and an error in Body with the other sections still populated. Also inspected 360 × 800 at 1.3× text. The overview shows the latest weight and its frequent action first. Sections use plain rows, keep all existing destinations, and use text labels for the weekly count and the last trained date. The chart is absent with two dates and has a labeled line based on the three distinct dates.

Findings from the Stitch comparison:

1. Body had a divider between its heading and the weight. In Stitch the divider separates the weight summary from its first destination. Moved the divider.
2. The unit carried the same visual weight as the number. Reduced the unit to secondary text with a smaller size.
3. At 360 dp and 1.3× text the first preview did not show the last rows. Added a separate scrolled render to check that the last rows land above the fixed navigation.
4. Empty/loading/error states left a large blank tail below Training. The content did not use the available viewport height, unlike the Stitch screen. The final iteration distributes that space between the three existing sections.

The renderer uses controlled preview data and does not exercise Android navigation, input behavior, or TalkBack.

## Final Android Compose render — iteration 2

Render: `:app:updateDebugScreenshotTest --tests '*OnboardingProgressScreenshotTestKt.ProgressWith*'`. These are Compose PREVIEW renders with controlled sample data, not device captures.

Compared with the approved [Stitch Progress reference](https://stitch.google.com/projects/13787104536198390534/screens/fab98d245b614456a6f0eefca02fdd4e). Final screenshots are saved here:

- `render_review/progress_overview_two_weigh_ins_dark_390x844.png`
- `render_review/progress_overview_chart_dark_390x844.png`
- `render_review/progress_overview_empty_dark_390x844.png`
- `render_review/progress_overview_loading_dark_390x844.png`
- `render_review/progress_overview_error_dark_390x844.png`
- `render_review/progress_overview_large_text_dark_360x800_fs1.3.png`
- `render_review/progress_overview_large_text_scrolled_dark_360x800_fs1.3.png`

### Final critique

- **Question and action:** Body weight and `Log weight` lead. Body, Strength, and Training follow the approved reading order.
- **Stitch comparison:** Flat Night Ledger surfaces, section dividers, labels, tab bar, and action placement match the approved reference. The chart appears only in the three-dated-weigh-in state and has dates, units, a daily-average label, and restrained guides. Strength copy follows the latest domain correction: confirmed records go through Records & trends, while historical estimates remain labeled as a legacy archive.
- **Data honesty:** The two-date state shows the threshold message without a chart. Empty, loading, and error states do not substitute fake weights or workout totals. The preview uses controlled fixtures; production values still come from the existing ViewModels.
- **Whitespace:** First render finding 4 (the short-data states left a large blank tail) is fixed. The three existing section groups now share the available height, so the final row sits above the bottom navigation. Rows retain a 48dp minimum touch target. No filler content was added.
- **Dynamic text:** At 360dp and 1.3×, long text wraps. The separate scrolled render shows the final row above navigation; the initial viewport remains available in the unscrolled render.
- **Functionality coverage:** All entries in `REDESIGN_INVENTORY.md` remain mapped to existing routes/actions. No calculation or storage path changed. Preview images do not prove tap behavior, Back handling, TalkBack order, or pixel contrast.

### Re-verification

Re-rendered and opened all seven images listed above after the spacing correction. Verified the divider placement, secondary weight unit, truthful chart threshold, loading/error/empty copy, larger-text wrap, and final-row clearance. New visual findings: none.

Before the PR #63 integration, :app:assembleDebug, :app:testDebugUnitTest, and :app:lintDebug passed on the standalone UI branch (622 tests, 0 failures). Full-app lint reported 149 warnings and 5 hints; none pointed to the modified Progress or screenshot-test files. The ZeroAI design gate passed its 11 self-test groups and render-evidence check; the targeted Compose scan reported 0 errors and 0 warnings.

Device-only interaction, TalkBack, and contrast-measurement checks remain pending because this pass used Compose preview renders, not a connected Android device.

## Latest integration check — 2026-11-30

After resolving the local merge against PR #63 head 35720cc941735ef8fae952c31e40c58196000e9d, regenerated and visually inspected all seven Compose preview screenshots listed above. The current “Records & trends” copy no longer presents legacy estimates as confirmed PRs; historical estimates remain separately labeled as “Legacy record archive.” The chart is shown only with three dated weigh-ins, and the two-date state keeps the threshold explanation. Empty, loading, and error fixtures remain truthful. Large-text initial and scrolled previews were reviewed. These are deterministic Compose preview renders, not device captures or proof of interaction behavior.

Combined verification status: :app:assembleDebug passed; :app:lintDebug passed (149 warnings and 5 hints across the project); the targeted screenshot render task passed. :app:testDebugUnitTest had 621 passing tests and one failure. The failure reproduced in isolation: AuditRegressionTestV4.committedReceiptRecoversExactPrsAndDatabaseSetsAfterCrashBeforeDraftClear fails at line 1244 because it expects a legacy PR record, while the integrated remote domain change intentionally stopped generating unsupported legacy PR rows. This domain/test expectation needs its technical owner to reconcile before the combined test gate is green. No domain code or test expectation was changed in this UI pass. git diff --check and git diff --cached --check passed.

The full-app screenshot-golden result remains separate: the earlier validator reported 30 matches, 42 differences, and 32 missing references across 104 previews. This Progress render review does not clear those results. Physical-device interaction and accessibility checks remain pending.

## Settings — supported fields, iteration 2 (2026-12-05)

**Screen question:** Can I safely change supported profile settings and manage my saved data?

**Renders:** deterministic Compose PREVIEW fixtures with controlled values, not the live Activity route:

- `render_review/settings_supported_dark_390x890_preview.png`
- `render_review/settings_supported_dark_360x800_fs1.3_preview.png`

Command: `:app:updateDebugScreenshotTest --tests '*ApprovedScreensComparisonScreenshotTestKt.SettingsFullScreenNightLedger*' --max-workers=1 --no-daemon`.

Compared with [the approved Stitch Settings reference](https://stitch.google.com/projects/14369859982852578965), the preview preserves the Night Ledger title, flat divided rows, supported profile values, data actions, and destructive action at the end. It retains the app's existing personal details and weight controls plus a Save/Cancel pair because those are real app capabilities. Workout reminders and a user-editable protein target remain omitted for this version; the user deferred them until their data-owner contracts are defined. No placeholder rows or fabricated values were added to production.

### First-pass critique and corrections

1. The comparison fixture said `Export My Data (CSV)`, but production exports JSON. Corrected the fixture to `Export My Data (JSON)`.
2. At 360dp and 1.3× text, `Personal details` wrapped while its value remained trailing, producing an awkward row. Disclosure values now move below labels when system font scale is increased; normal-size rows keep the trailing-value composition.
3. Source audit found weekly sessions and units persisted immediately even though the rest of the profile used Save/Cancel. Both are now staged with the profile and saved through the existing preference write. Cancel/Back discard the draft. Unit selection uses radio-button semantics, and its weight drafts convert before validation.

### Re-verification

Re-rendered and opened both fixtures after the corrections. The 390dp standard-text preview retains its original row rhythm and Save/Cancel hierarchy. The 360dp / 1.3× preview stacks disclosure labels and values without overlap; the rest continues below the scroll viewport. The screen remains a plain list with no new card layers, gradients, glow, or filler.

- Function inventory: 10 pre-change items; 10 still represented; 0 removed. Export, privacy/terms links, and reset confirmation remain in the production source.
- Accessibility spot-check: disclosure rows and actions keep 48dp minimum targets; selected unit state is semantic; enlarged text no longer collides. Numeric contrast, TalkBack order, IME, system Back, and device navigation are NOT_TESTED.
- Data/state review: actual route reads saved preference flows; preview values are examples only. Save-error, export-warning, reset-confirmation, and saving states were not rendered in this preview.
- Device verification: NOT_TESTED — no Android device or configured emulator is available.
