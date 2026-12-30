# Dawn 1.10 release checklist

This update preserves the package ID `me.colinmarsch.dawn` and existing preferences and streak history. It targets Android 17 (API 37), retains Android 7.0 (API 24) as minSdk, and proposes versionCode 11/versionName 1.10. **Confirm versionCode 11 exceeds every previously uploaded Play Console version before signing.**

## Build

Use JDK 17+, Android SDK platform 37.0 and build tools 36.0.0.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:bundleRelease
```

The release AAB is unsigned by design. Sign it with the existing Play upload key (never commit key files or passwords). If Play App Signing is enabled and the upload key is lost, request an upload-key reset rather than changing application ID.

## Device testing before publishing

Use a physical Android 17 phone and at least one Android 12/13 device or emulator. Do not rely on build success as evidence that alarms wake a locked phone.

- Install the previous Play version, create streak history and settings, then update with matching signing keys. Verify history and settings persist. Re-set any alarm created by the legacy version; its schedule cannot reliably be recovered.
- Test fresh installation, notification permission denied and later granted, Android 12 exact alarm access denied and later granted, and full-screen alert permission granted/denied.
- Verify scheduled alarm fires awake, locked, in Doze, following process death, after normal reboot and user unlock, and after a package update; dismiss and ensure it never fires. Dawn currently does not promise alarms before the first unlock after reboot.
- Verify audio, ringtone preview, notification Stop/Snooze, lock screen presentation, snooze duration, countdown, success/failure calendar, and no duplicate streaks. Confirm with alarm volume enabled and in both themes.
- Check edge-to-edge on narrow screens, landscape/tablets, and larger font sizes. Verify calendar month navigation, state recovery and day coloring.
- Check Play pre-launch report and AAB native-library/16 KB compatibility; project has no intentional native dependencies.

## Play Console

1. Confirm the existing app's status, signing and versionCode.
2. Upload a signed release AAB to internal testing. Use the Play-generated install link to test the update over the published app.
3. Update App content: declare alarm clock as core functionality for USE_EXACT_ALARM and USE_FULL_SCREEN_INTENT; declare media playback foreground service only for user-set ringing alarms, providing required demonstration video if asked. Confirm data safety, ads, target audience, and content rating against the actual app and any feedback collection.
4. Supply a public, active, non-PDF privacy policy URL (host the repository's PRIVACY.md as a web page; verify access). The policy text is also accessible in app settings.
5. Review release notes and listing screenshots; submit the internal test, then staged production rollout after device tests pass. Do not publish until you have verified reliable alarm delivery.

References: [target SDK requirements](https://support.google.com/googleplay/android-developer/answer/11926878), [sensitive permissions](https://support.google.com/googleplay/android-developer/answer/16558241), [foreground services](https://support.google.com/googleplay/android-developer/answer/13392821), [Android 17 behavior changes](https://developer.android.com/about/versions/17/behavior-changes-17).
