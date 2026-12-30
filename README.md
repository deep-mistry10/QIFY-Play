# QIFY Video 1.0.0

An independent Android WebView client focused on YouTube. It loads the actual mobile site, not a recreated official app. The QIFY controls have no URL/address field and use original dark mint branding.

## Features

- Starts on the real YouTube mobile website automatically.
- Original toolbar with Home, Refresh and Options; no general browsing address field.
- Main-frame HTTPS allowlist for YouTube and necessary Google sign-in/consent pages. External navigation is blocked on a best-effort basis.
- Fullscreen video via WebChromeClient, Android Back to exit fullscreen, native history.
- Cookie persistence and clear browsing data action.
- Optional basic ad-host filter enabled by default, with an off switch if playback fails.
- Secure WebView defaults: no cleartext, no file/content access, no mixed content, no unsafe SSL exceptions, no camera/microphone permissions.
- No backend, account database, injected JavaScript bridges, or app-owned ads. Internet permission only.
- App shell has a dark theme; the website uses its own theme.

## Important limitations

This is a WebView, not Brave or GeckoView. It does not contain Brave Shields. The small list of commonly used advertising hostnames is only best-effort. YouTube delivers some ads from its own video infrastructure, and may detect ad filters. Ad-free playback cannot be guaranteed. Turn the filter off if it affects playback.

Google may refuse authentication in embedded user agents; sign-in is not guaranteed. Do not enter credentials into unexpected pages. The app does not manipulate Google's login or bypass its security checks. Website functionality can change without any app update. The allowlist is intended as an app navigation control, not a hardened parental-control or browser sandbox.

Min Android version: Android 7.0 (API 24). Compile SDK 35; target SDK 34 for this standalone prototype. Before public distribution, review the current store target/API requirements, YouTube terms and applicable policies. No affiliation with YouTube or Google.

## Validation

The pure-Java URL policy tests (26 checks) passed, Android XML resources parsed successfully, and the official wrapper JAR checksum was verified. The Android SDK and emulator were unavailable in the build environment, so no APK was built and device playback, login, filtering and fullscreen behavior remain to be tested.

Run the URL policy tests locally with JDK 17 or newer:

```powershell
mkdir test-classes
javac -d test-classes app/src/main/java/site/qify/video/UrlPolicy.java tests/UrlPolicyTest.java
java -cp test-classes site.qify.video.UrlPolicyTest
```

Device smoke test:
1. Launch and verify the mobile homepage loads.
2. Search and play a video. Tap fullscreen; press Back.
3. Tap Home and Refresh. Test an external link; it should not open a general web page.
4. Toggle filtering off and on; compare playback. Expect occasional ads.
5. Try sign-in only if the official page is available; never bypass an embedded-browser restriction.
6. Rotate the phone and verify that the current page is retained.
7. Clear browsing data, close and relaunch the app.
