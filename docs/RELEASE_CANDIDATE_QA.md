# Release candidate acceptance — 2026-11-29
No production release authorized. Record exact commit, artifact SHA-256, device model, Android version, page size, test date and evidence for each item. A debug pass does not substitute for signed minified release.

| Gate | Acceptance / evidence |
|---|---|
| CI | Android unit tests, lint, APK, palette, runtime OSV report (no known findings or documented remediation), native alignment. |
| Fresh install | API 24 minimum, representative API 34/35/36; onboarding, exercise library, plan import, first session. |
| In-place upgrade | Install prior supported signed build with real fixture records, upgrade with same certificate; verify all records, settings, pending draft, meal/weight history, v39 indices and exact aggregate values. Never uninstall to bypass migration. |
| 16 KB runtime | Android 15+ 16 KB device/emulator; adb shell getconf PAGE_SIZE returns 16384. Install signed minified APK or bundle-generated splits; launch, Room/DataStore reads/writes, Compose charts. Check bundletool dump config for PAGE_ALIGNMENT_16K, then zipalign -c -P 16 4 on generated APKs. |
| Workout | Double tap start/complete/finish, repeated exercise occurrences, grouped/advanced sets, rest adjustment, full and partial save, stale actions. Compare saved records against entered values. |
| Process recovery | Force process kill during confirmed set/rest, final save and reset; reopen, confirm durable snapshot or recovery retry, no duplicates or resurrected data. Test reboot separately. |
| Background timers | Exact access denied/granted/revoked; notification denied; screen off, Doze, background/foreground, reboot. In-app countdown correct; document delayed or missing OS alerts. |
| Nutrition/weight | Same-day multiple entries, edits/deletes, local midnight and timezone change, cross-week reschedule, calorie budget closure, no stale target after alignment settles. |
| Privacy | Export via SAF, JSON round trip inspection; reset deletes private records/photos/drafts; user-owned exports remain; no unexpected network before optional video. |
| Accessibility and performance | Large font, TalkBack, small screen, dark theme; frame timing, cold startup and memory on low-end hardware. Record actual measurements. |
| Release security | Explicit signing credentials, public privacy and terms, verified production signature, minified Gson restoration, resolved dependency scan, build-tool review. |
| Play Console | Owner verifies Data safety, health apps declaration, foreground service justification/demo, current target SDK requirements, listing and asset rights. |

Outstanding owner actions: public legal URLs, upload key (never paste secrets in chat), verified media/font provenance, Play Console declarations and access to physical device. No tag until all blockers closed.

## Minified CI smoke
The new Minified release smoke workflow builds actual release APK/AAB with R8/resource shrinking, release lint, static ELF/ZIP and signature checks. Disposable 7-day CI certificate and reserved example.invalid legal URLs are test-only; no production secret, artifact distribution or Play upload. Only build evidence (mapping, signatures, checksums, lint) and runtime test results archived. It then targets the release build for instrumentation on an API 35 x86_64 emulator. Literal historical JSON fixtures exercise active-set, nested volume/progression proposal and receipt field names; real application initialization and Room same-day writes checked. Emulator page size recorded, not assumed 16 KB. Test instrumentation can change R8 keep behavior versus uninstrumented artifact, so production device/split QA remains open. No actual execution claim until CI reports results.
