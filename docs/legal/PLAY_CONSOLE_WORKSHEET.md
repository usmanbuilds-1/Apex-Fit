# Play Console submission worksheet — owner review required

Based on inspected debug build and repository, not a completed legal declaration. Use actual signed production build and final third-party data handling to answer Play Console questionnaires.

- App identity: com.apexfit.app; developer legal name and monitored contact must match listing.
- Public policy: non-geofenced, accessible HTTPS privacy policy in Play Console and in-app; configure PRIVACY_POLICY_URL and TERMS_URL repository variables. Drafts are not published.
- Health apps declaration: fitness/training and nutrition/weight tracking; identify applicable categories in the current questionnaire. No medical-device claim; explain informational estimates and uncertainty.
- Data safety: distinguish on-device-only fitness/profile/photos from optional embedded YouTube data transfer and user-directed document export. Verify YouTube/WebView and other SDK collection, purposes, retention, encryption and applicable sharing exceptions against Google definitions. Do not automatically mark "no data collected" based on offline-first architecture.
- Permissions: INTERNET; POST_NOTIFICATIONS; VIBRATE; FOREGROUND_SERVICE and SPECIAL_USE for ongoing user-started workout; SCHEDULE_EXACT_ALARM optional special access; RECEIVE_BOOT_COMPLETED for rescheduling permitted work. No broad media, location or camera permission in inspected main manifest. Verify merged release manifest and library-added permissions.
- Foreground service: provide screen recording of workout start, ongoing notification/background behavior, stop at session end and user control; use actual Play declaration requirements.
- Audience: owner determines target age and applicable Families requirements. Do not invent a children/adult-only declaration.
- Listing: no guaranteed hypertrophy, exact calorie needs, injury prediction, or medical claims. Avoid suggesting pictured athletes endorse app.
- Native compatibility: static debug alignment passed; test signed minified split APKs on a 16 KB device.
- Signing: configure upload keystore through GitHub Actions secrets, never post it in chat; validate Play signing and upgrade certificate.
- Data deletion: local Reset all data available, external exports remain outside app control. Confirm whether account deletion requirement applies; inspected version has no account system.
- Asset rights: close outstanding items in RELEASE_ASSET_REGISTER.md before production tag.

Official references:
https://support.google.com/googleplay/android-developer/answer/10144311
https://support.google.com/googleplay/android-developer/answer/16679511
https://support.google.com/googleplay/android-developer/answer/13392821
https://developers.google.com/youtube/terms/developer-policies
https://developer.android.com/guide/practices/page-sizes
