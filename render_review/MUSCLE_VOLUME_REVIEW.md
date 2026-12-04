# Muscle Volume — Render Review

## Approved source and scope

- Stitch reference: [Muscle volume — Refined](https://stitch.google.com/projects/13787104536198390534/screens/558eff060f314e1d98635ef1c79430aa)
- Product rules: `DESIGN.md`, Muscle volume and Truthful states.
- Scope: visual hierarchy, period controls, honest empty states, and presentation of recorded direct sets. No calculation, attribution, persistence, or training algorithm changes.
- Periods: Week, Month, and Year remain available per the user's latest instruction.

## Baseline critique

Compared the existing Compose `MuscleVolumeWithTraining` and `MuscleVolumeSelectedMuscle` renders against the approved Stitch screen and `DESIGN.md`.

1. The filled, oversized Week/Month/Year selector dominated the screen; Stitch uses quiet text tabs with a selected underline.
2. The overview placed a full period-comparison block before the anatomy, pushing the primary volume visualization down. The comparison belongs in the selected-muscle detail; the ranked overview can show concise per-muscle deltas.
3. The detail view prominently showed a fractional-set estimate, derived from direct plus half of secondary sets. `DESIGN.md` explicitly disallows fractional “effective sets” without a validated model.
4. The no-training state rendered a complete zero-colored anatomy and a list seeded by every canonical muscle, which could make missing training appear to be measured zero performance.
5. The overview did not state its total direct-set count; period dates and navigation also used verbose labels instead of the reference's compact date range and arrow controls.
6. The approved anatomy was kept at its existing 320dp maximum width to respect the user's prior request that muscles remain large enough to tap.

## Changes made before re-render

- Replaced the filled segmented selector with accessible Week/Month/Year text tabs and an underline.
- Changed the breadcrumb to a compact arrow + parent label; changed period navigation to arrow controls and a compact exact date range.
- Moved period comparison into the selected-muscle detail.
- Removed the fractional-set presentation while leaving its domain value and all calculations untouched.
- Restricted the ranked list to muscles with direct work in the selected or previous comparison period; added the truthful total direct-set count.
- Removed the anatomy and zero rows when the selected period has no direct work. Previous-period muscles remain available when relevant.
- Added a 1.3 font-scale render and made screenshot fixtures include the production date-navigation controls.
- Updated `DESIGN.md` to preserve the user's Week/Month/Year requirement.

## First render critique and second-pass corrections

The first corrected render improved the reference match, but review found four remaining issues:

1. The selected tab underline spanned its entire third of the screen; it now sits under the label.
2. The no-data message left most of the viewport empty; it now sits in a restrained, vertically balanced empty state with no fake anatomy or zero rows.
3. The overview still exposed target-loading/help text before a muscle was selected; target status now appears only in its drill-down.
4. Weekly muscle detail could show a comparison placeholder even when equivalent comparison windows did not exist; comparison details now appear only when both windows exist.

## Final critique and verification

- Re-rendered 13 Compose previews, including Week, Month, Year, direct-work and no-direct-work states, selected-muscle detail, matched and zero-baseline comparisons, weekly targets, loading, load error, 320dp width, and font scale 1.3.
- Added and visually inspected `MuscleVolumeRankedListScrolledAboveBottomNav` at 390×844 with the production four-tab `BottomNavBar` pinned below the scroll area. The initial viewport intentionally prioritizes the heatmap and reaches the `Muscles` heading; after scrolling, the final ranked rows remain fully visible above navigation.
- Visually inspected the generated images in `app/src/screenshotTestDebug/reference/com/apexfit/app/ui/screens/MuscleVolumeScreenshotTestKt/` against the approved Stitch reference and `DESIGN.md`.
- The anatomy stays at its existing 320dp maximum width for tapability. Empty data no longer presents a zero-filled anatomy or canonical zero rows.
- The comparison stays in the drill-down and shows only when both equivalent periods exist. Year remains available alongside Week and Month.
- `:app:updateDebugScreenshotTest --tests '*MuscleVolumeScreenshotTestKt.MuscleVolumeRankedListScrolledAboveBottomNav*'`: **BUILD SUCCESSFUL**.
- `:app:validateDebugScreenshotTest --tests '*MuscleVolumeScreenshotTestKt.MuscleVolumeRankedListScrolledAboveBottomNav*'`: **BUILD SUCCESSFUL**; the scrolled render matches its reference.
- `git diff --check`: clean.
- No Android device is connected; touch behavior and TalkBack were not device-tested. Controls use semantic tabs, labeled 48dp icon buttons, and 48dp-minimum list rows.

No calculation, database, muscle attribution, or training-engine code was modified.
