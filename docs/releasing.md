# Builds and releases

## Building

Requirements: JDK 17+ and the Android SDK with platform `android-37.2`
(Android Studio installs it on sync).

With Nix, `nix develop` (or direnv, via `.envrc`) gives a shell with JDK 21
and exactly the SDK packages the build uses (`flake.nix`), including on NixOS.
There, don't keep a `local.properties` with another `sdk.dir`: it would
override the shell's `ANDROID_HOME`.

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # JVM + Robolectric tests (first run downloads
                                 # Robolectric's Android runtime, a few hundred MB)
./gradlew lintDebug
```

`minSdk` 26 (Android 8.0), `targetSdk` 36, `compileSdk` 37.2 (required by the
current AndroidX libraries).

## Automatic builds

GitHub Actions (`.github/workflows/android.yml`) runs tests, lint, and both debug
and optimized release builds on every push and pull request. Download the
`app-debug` artifact for the debug APK or the `pbm-<date>-<commit>` artifact for
the optimized APK from the run's **Artifacts**. You can also start the same
workflow manually from the **Actions** tab. Builds from the default branch use
the release signing key when configured; builds from pull requests and other
branches use a temporary key and need the previous app uninstalled first.

## Publishing a release

To publish a release, open the repository's **Actions** tab, pick **Release**,
click **Run workflow** and enter a version such as `v0.2.0` (or push that tag).
`.github/workflows/release.yml` tests and builds the app and creates a GitHub
release with the APK, using `docs/releases/<version>.md` as release notes if
present.

The app's version comes from git, so nothing has to be edited for a release. A
release is named after its tag (`0.1.7`); any other build after the commit it was
made from (`0.1.7-3-g1a2b3c4` is three commits after `v0.1.7`, and
`git checkout v0.1.7-3-g1a2b3c4` gets its code). **Settings → General** and crash
reports show it. The version code follows from it (`0.1.7` is 107000, three
commits later is 107003), so later builds always install over earlier ones.

## Release signing (one-time setup)

Releases carry an optimized APK signed with your own key once the key is in the
repository's secrets; until then they carry the debug-signed APK.

1. Create a keystore (`keytool` comes with the JDK; it asks for a password, which
   is used for both the keystore and the key):
   `keytool -genkeypair -v -keystore pbm-release.jks -alias pbm -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=PBM"`
   `-dname` sets the name in the key's certificate and skips keytool's
   questions (name, organization, city…). Android doesn't check these, but
   anyone can read them from a published APK, so keep them non-personal.
2. Base64-encode it: `base64 -w0 pbm-release.jks` (Linux), `base64 -i pbm-release.jks`
   (macOS) or, in PowerShell,
   `[Convert]::ToBase64String([IO.File]::ReadAllBytes("pbm-release.jks"))`.
3. On GitHub, open **Settings → Secrets and variables → Actions → New repository
   secret** and add `RELEASE_KEYSTORE_BASE64` (the base64 text),
   `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` (`pbm`) and
   `RELEASE_KEY_PASSWORD` (the same password).
4. Back up `pbm-release.jks` and the password somewhere safe outside GitHub:
   secrets can't be read back, and every update must be signed with this key.

To sign a release build locally, set the same values as environment variables
(`RELEASE_KEYSTORE_FILE` is the path to the `.jks` file) and run
`./gradlew assembleRelease`.
