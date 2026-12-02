# Progress overview redesign inventory

- Branch base: PR #63 at `15852a3d4eec28ceab562d78cf01bd0742366e93`. ZeroAI reference: `8df7cd6f851cf4800545a1ba7b9934eff879c5aa`.
- [Stitch reference](https://stitch.google.com/projects/13787104536198390534/screens/fab98d245b614456a6f0eefca02fdd4e)
- First question: how is my training and body changing? Show weight and the frequent log action first. Use flat, named sections with full details one tap away.
- Guidance: `TS-R0175` screen question and main action, `TS-R0174` honest numbers, `DIG-004` chart labels and units, `A11Y-002` Android touch targets, `A11Y-006` readable state labels, and `FP-023` preserve capabilities.

| Existing behavior | Place in the design |
| --- | --- |
| Latest weight, goal context, weekly rate and chart after three distinct dates | Body. Same daily averaging and weekly rate. |
| Log, edit or delete weight, with undo and save feedback | Body. Existing log dialog and Measurements route. |
| See and edit measurements. Choose and compare private photos. | Body. Direct photos shortcut and original Measurements entry. |
| Compare confirmed records and trends by exercise. Keep historical, unverified PR estimates identifiable as legacy data. | Strength routes to confirmed Records & trends. The separate Legacy record archive route keeps historical estimates labeled as unverified. The overview does not promote archive data to a current PR. |
| See weekly workout count and review sessions and receipts | Training. Existing Workout History route. |
| Open calendar and rescheduling actions, and review weekly or monthly reports | Training. Reports stay inside the calendar route. |
| Open muscle volume, training history, and fatigue/deload | Training. Three existing routes. The preview shows the most recently trained muscle and date. |
| Review and manage custom goals | Goals in the Progress header. Existing destination. |

Overview previews use sample data. Production uses existing flows and calculations. Chart presentation adds labels and guides. Complete records and muscle history stay available in their detail routes. Verify Back from detail, weight saves, chart threshold, larger text, and TalkBack on the Android app.
