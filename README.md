# 1DM Clone

Multi-threaded download manager with a built-in browser, media sniffer (HLS/DASH), torrent-file support, ad-blocker and file manager.

## Download the APK

Latest build: https://github.com/chainatelapoka-hue/1download-manager/releases/latest/download/1DM-Clone.apk

Every push to `main` rebuilds the APK through GitHub Actions (`.github/workflows/build-apk.yml`) and updates that release.

## Build locally

Requirements: Android Studio (or JDK 17 + Android SDK with platform 36), `minSdk` 24.

```bash
./gradlew :app:assembleRelease   # output: app/build/outputs/apk/release/
```

Without a keystore the release APK is signed with the standard debug key (installable, but not for Play Store).

## Release signing (for Play Store)

Set these as environment variables or GitHub Actions secrets:

| Name | Purpose |
|---|---|
| `KEYSTORE_PATH` | Path to the upload `.jks` file |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias (default `upload`) |
| `KEY_PASSWORD` | Key password |

Never commit `.jks` or `.keystore` files; `.gitignore` blocks them.
