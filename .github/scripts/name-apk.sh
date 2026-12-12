#!/usr/bin/env bash
# Names the optimized APK after the date and commit, and makes sure it is installable:
# a release-key-signed build is used as is; an unsigned one (no release key in the secrets)
# is signed with a throwaway key. Writes the name to $GITHUB_OUTPUT and a note to the summary.
set -euo pipefail

OUT_DIR=app/build/outputs/apk/release
NAME="pbm-$(date -u +%Y%m%d)-${GITHUB_SHA::7}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/null}"

if [ -f "$OUT_DIR/app-release.apk" ]; then
  cp "$OUT_DIR/app-release.apk" "$NAME.apk"
  echo "Signed with the release key: installs over earlier builds and releases, keeping the app's data." >> "$SUMMARY"
else
  BUILD_TOOLS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
  KEYSTORE="${RUNNER_TEMP:-/tmp}/throwaway.jks"
  rm -f "$KEYSTORE"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass throwaway -keypass throwaway -alias throwaway \
    -keyalg RSA -keysize 2048 -validity 30 -dname "CN=PBM test build" > /dev/null
  "$BUILD_TOOLS/zipalign" -p -f 4 "$OUT_DIR/app-release-unsigned.apk" "$NAME-aligned.apk"
  "$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:throwaway --out "$NAME.apk" "$NAME-aligned.apk"
  rm -f "$NAME-aligned.apk" "$NAME.apk.idsig"
  echo "::warning::No release signing key in the repository secrets, so this APK is signed with a throwaway key. Uninstall the app before installing it (that erases its saved library, queue and settings), or add the release signing secrets (see the README)."
  echo "Signed with a throwaway key: uninstall the app before installing it. Add the release signing secrets (see the README) so builds install over each other." >> "$SUMMARY"
fi

echo "name=$NAME" >> "${GITHUB_OUTPUT:-/dev/null}"
