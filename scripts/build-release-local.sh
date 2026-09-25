#!/bin/bash
# Offline personal release. Signing credentials are read from private files only.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
TASK_ROOT="$PWD"
SDK="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
CACHE="${GRADLE_ARTIFACT_CACHE:-$PWD/.gradle-home/caches/modules-2/files-2.1}"
BT="$SDK/build-tools/36.1.0"
OUT="$PWD/app/build/release-direct"
APK="$PWD/artifacts/webtoon-remote-release.apk"
PREVIOUS_APK="$PWD/artifacts/webtoon-remote-release-0.1.4.apk"
PREVIOUS_EVIDENCE="$PWD/artifacts/release-0.1.4"
DEBUG="$PWD/artifacts/webtoon-remote-debug.apk"
KEYSTORE="$PWD/signing/webtoon-remote-release.p12"
PASSWORD="$PWD/signing/release-password.txt"
mkdir -p "$OUT" artifacts
[ -f "$DEBUG" ] || { echo 'Required existing debug APK is missing.' >&2; exit 1; }
shasum -a 256 "$DEBUG" > "$OUT/debug-before.sha256"
check_debug() { shasum -a 256 -c "$OUT/debug-before.sha256"; }
finish() {
    local result=$?
    check_debug || exit 1
    exit "$result"
}
trap finish EXIT

[ -s "$KEYSTORE" ] && [ -s "$PASSWORD" ] || { echo 'Existing release signing files are required; refusing to create a new identity.' >&2; exit 1; }
git check-ignore -q signing/webtoon-remote-release.p12
git check-ignore -q signing/release-password.txt
chmod 700 signing
chmod 600 "$KEYSTORE" "$PASSWORD"

if [ ! -e "$PREVIOUS_APK" ]; then
    "$BT/aapt2" dump badging "$APK" > "$OUT/previous-badging.txt"
    rg -q "package: name='dev.personal.webtoonremote' versionCode='5' versionName='0.1.4'" "$OUT/previous-badging.txt"
    "$BT/apksigner" verify "$APK"
    cp "$APK" "$PREVIOUS_APK"
    mkdir -p "$PREVIOUS_EVIDENCE"
    for previous in artifacts/BUILD-EVIDENCE-RELEASE.md artifacts/BUILD-EVIDENCE-0.1.4.md artifacts/RELEASE-SHA256SUMS artifacts/release-*.log artifacts/release-*.txt; do
        [ ! -f "$previous" ] || cp "$previous" "$PREVIOUS_EVIDENCE/"
    done
    shasum -a 256 "$PREVIOUS_APK" > "$PREVIOUS_EVIDENCE/archived-apk.sha256"
fi
"$BT/aapt2" dump badging "$PREVIOUS_APK" > "$OUT/previous-badging.txt"
rg -q "package: name='dev.personal.webtoonremote' versionCode='5' versionName='0.1.4'" "$OUT/previous-badging.txt"
[ -f "$PREVIOUS_EVIDENCE/archived-apk.sha256" ] || { echo 'Preserved release hash evidence is missing; refusing to overwrite artifacts.' >&2; exit 1; }
shasum -a 256 -c "$PREVIOUS_EVIDENCE/archived-apk.sha256"
if [ -f "$APK" ]; then
    "$BT/aapt2" dump badging "$APK" > "$OUT/current-badging.txt"
    if rg -q "versionCode='5' versionName='0.1.4'" "$OUT/current-badging.txt"; then
        cmp -s "$APK" "$PREVIOUS_APK" || { echo 'Existing 0.1.4 artifact differs from its archive.' >&2; exit 1; }
    fi
fi
"$BT/apksigner" verify --verbose --print-certs "$PREVIOUS_APK" > "$OUT/previous-signature.log"
PREVIOUS_CERT=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$OUT/previous-signature.log")
[ -n "$PREVIOUS_CERT" ]
PREVIOUS_SHA=$(shasum -a 256 "$PREVIOUS_APK" | cut -d ' ' -f1)
jar_path() {
    local matches=("$CACHE/$1/$2/$3"/*/*.jar)
    [ -f "${matches[0]}" ] || { echo "Missing cached artifact: $1:$2:$3" >&2; exit 1; }
    printf '%s' "${matches[0]}"
}
STDLIB=$(jar_path org.jetbrains.kotlin kotlin-stdlib 2.2.20)
ANNOTATIONS=$(jar_path org.jetbrains annotations 13.0)
COMPILER="$(jar_path org.jetbrains.kotlin kotlin-compiler-embeddable 2.2.20):$STDLIB:$(jar_path org.jetbrains.kotlin kotlin-script-runtime 2.2.20):$(jar_path org.jetbrains.kotlin kotlin-reflect 1.6.10):$(jar_path org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.8.0):$ANNOTATIONS"
JUNIT=$(jar_path junit junit 4.13.2)
HAMCREST=$(jar_path org.hamcrest hamcrest-core 1.3)
ANDROID="$SDK/platforms/android-36/android.jar"
{ rg --files app/src; printf '%s\n' scripts/build-release-local.sh scripts/lint-local.sh app/build.gradle.kts; } | sort | while IFS= read -r source; do shasum -a 256 "$source"; done > "$OUT/source-before.sha256"

echo 'Compiling current sources and existing JVM tests'
java -cp "$COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$ANDROID:$STDLIB:$ANNOTATIONS" -d "$OUT/app.jar" app/src/main/java/dev/personal/webtoonremote/*.kt
java -cp "$COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$OUT/app.jar:$STDLIB:$JUNIT" -d "$OUT/tests.jar" app/src/test/java/dev/personal/webtoonremote/*.kt
java -cp "$OUT/app.jar:$OUT/tests.jar:$STDLIB:$JUNIT:$HAMCREST" org.junit.runner.JUnitCore dev.personal.webtoonremote.RemoteLogicTest dev.personal.webtoonremote.RemoteSettingsTest dev.personal.webtoonremote.LaunchInitializationTest | tee artifacts/release-tests.log
TEST_COUNT=$(sed -nE 's/^OK \(([0-9]+) tests?\)$/\1/p' artifacts/release-tests.log)
[ -n "$TEST_COUNT" ]

echo 'Packaging release identity 0.1.5 (6), debuggable=false'
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/resources.zip"
sed -e 's/<manifest /<manifest package="dev.personal.webtoonremote" /' -e 's/<application /<application android:debuggable="false" /' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/unsigned.apk" --manifest "$OUT/AndroidManifest.xml" -I "$ANDROID" --min-sdk-version 26 --target-sdk-version 36 --version-code 6 --version-name 0.1.5 "$OUT/resources.zip"
DEX_OUT=$(mktemp -d "$OUT/dex.XXXXXX")
"$BT/d8" --release --lib "$ANDROID" --min-api 26 --output "$DEX_OUT" "$OUT/app.jar" "$STDLIB" "$ANNOTATIONS"
(cd "$DEX_OUT" && zip -q -u "$OUT/unsigned.apk" classes*.dex)
"$BT/zipalign" -f -P 16 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo 'Reusing existing private release signing identity'
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias webtoonremote-release --ks-pass "file:$PASSWORD" --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out "$OUT/candidate.apk" "$OUT/aligned.apk" < /dev/null

"$BT/apksigner" verify --verbose --print-certs "$OUT/candidate.apk" > artifacts/release-signature.log
rg -q 'Verified using v2 scheme .*: true' artifacts/release-signature.log
rg -q 'Verified using v3 scheme .*: true' artifacts/release-signature.log
rg -q 'Signer #1 key size \(bits\): 2048' artifacts/release-signature.log
if rg -qi 'Android Debug|androiddebugkey' artifacts/release-signature.log; then echo 'Unexpected debug signer' >&2; exit 1; fi
"$BT/apksigner" verify --print-certs "$DEBUG" > "$OUT/debug-signature.log"
RELEASE_CERT=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' artifacts/release-signature.log)
DEBUG_CERT=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$OUT/debug-signature.log")
[ -n "$RELEASE_CERT" ] && [ "$RELEASE_CERT" != "$DEBUG_CERT" ]
[ "$RELEASE_CERT" = "$PREVIOUS_CERT" ] || { echo 'Signing certificate differs from preserved 0.1.4 release.' >&2; exit 1; }
printf 'PASS: release certificate matches preserved 0.1.4: %s\n' "$RELEASE_CERT" > artifacts/release-signing-continuity.log
"$BT/zipalign" -c -v -P 16 4 "$OUT/candidate.apk" > artifacts/release-alignment.log
"$BT/aapt2" dump badging "$OUT/candidate.apk" > artifacts/release-badging.txt
"$BT/aapt2" dump xmltree "$OUT/candidate.apk" --file AndroidManifest.xml > artifacts/release-manifest.txt
rg -q "package: name='dev.personal.webtoonremote' versionCode='6' versionName='0.1.5'" artifacts/release-badging.txt
rg -q "launchable-activity: name='dev.personal.webtoonremote.MainActivity'" artifacts/release-badging.txt
rg -q 'android.intent.action.MAIN' artifacts/release-manifest.txt
rg -q 'android.intent.category.LAUNCHER' artifacts/release-manifest.txt
if rg -q '^application-debuggable' artifacts/release-badging.txt; then echo 'Unexpected debuggable APK' >&2; exit 1; fi
rg -q 'android:debuggable.*=false' artifacts/release-manifest.txt
unzip -t "$OUT/candidate.apk" > artifacts/release-archive.log
unzip -Z1 "$OUT/candidate.apk" > "$OUT/archive-entries.txt"
unzip -p "$OUT/candidate.apk" > "$OUT/archive-content.bin"
assert_no_match() {
    local result=0
    rg "$@" || result=$?
    if [ "$result" -ne 1 ]; then
        echo 'Credential scan matched a forbidden pattern or could not complete.' >&2
        exit 1
    fi
}
assert_no_match -aiq '(keystore|password|\.(p12|jks|pem|key)$)' "$OUT/archive-entries.txt"
assert_no_match -aq -- '(-----BEGIN ([A-Z ]+)?PRIVATE KEY-----|androiddebugkey|CN=Android Debug)' "$OUT/archive-content.bin"
assert_no_match -aFq -f "$PASSWORD" "$OUT/archive-content.bin" "$OUT/candidate.apk"
printf '%s\n' 'PASS: no credential-like archive entries, private-key PEM markers, debug-key markers, or exact private signing password in raw/decompressed APK. No matched content emitted.' > artifacts/release-credential-scan.log
shasum -a 256 -c "$OUT/source-before.sha256" > artifacts/release-source-stability.log
cp "$OUT/candidate.apk" "$APK"
chmod 644 "$APK"
check_debug > artifacts/release-debug-preserved.log
shasum -a 256 -c "$PREVIOUS_EVIDENCE/archived-apk.sha256" > artifacts/release-previous-preserved.log
shasum -a 256 "$APK" > artifacts/RELEASE-SHA256SUMS
cp "$OUT/source-before.sha256" artifacts/release-source-sha256.txt

LINT_EXIT=0
LINT_VERSION_CODE=6 LINT_VERSION_NAME=0.1.5 LINT_CLASSES="$OUT/app.jar" LINT_REPORT="$TASK_ROOT/artifacts/release-lint.txt" ./scripts/lint-local.sh > artifacts/release-lint.log 2>&1 || LINT_EXIT=$?
GRADLE_EXIT=0
GRADLE_USER_HOME="$TASK_ROOT/.gradle-home" ./gradlew test lint assembleRelease --offline > artifacts/release-gradle.log 2>&1 || GRADLE_EXIT=$?
SIZE=$(wc -c < "$APK" | tr -d ' ')
SHA=$(shasum -a 256 "$APK" | cut -d ' ' -f1)
cat > artifacts/BUILD-EVIDENCE-RELEASE.md <<REPORT
# Personal release build evidence

Generated UTC: $(date -u '+%Y-%m-%dT%H:%M:%SZ')

- APK: artifacts/webtoon-remote-release.apk
- Package: dev.personal.webtoonremote; versionCode 6; versionName 0.1.5
- debuggable=false verified in binary manifest; absent from aapt2 application-debuggable flags
- Size: $SIZE bytes
- SHA-256: $SHA
- Certificate SHA-256: $RELEASE_CERT
- Signer: Webtoon Remote Personal Release; RSA-2048; existing persistent local PKCS12 identity reused; certificate equals preserved 0.1.4 release and differs from debug
- Preserved 0.1.4 APK: artifacts/webtoon-remote-release-0.1.4.apk; SHA-256: $PREVIOUS_SHA; prior evidence: artifacts/release-0.1.4/
- Private signing directory mode 700; keystore/password modes 600; both ignored. Password is never logged or passed as a command-line value.

## Commands and results

- scripts/build-release-local.sh: Kotlin 2.2.20 compilation; JUnitCore RemoteLogicTest, RemoteSettingsTest and LaunchInitializationTest: $TEST_COUNT tests passed (release-tests.log).
- aapt2 compile/link: success, current sources/resources, release version 0.1.5 (6).
- d8 --release --min-api 26: success. zipalign -f -P 16 4: success.
- apksigner sign: v2/v3 enabled, v1/v4 disabled. apksigner verify --verbose --print-certs: exit 0, v2/v3 verified (release-signature.log).
- Certificate continuity: matches verified preserved 0.1.4 APK (release-signing-continuity.log); prior APK unchanged (release-previous-preserved.log).
- zipalign -c -v -P 16 4: exit 0 (release-alignment.log). No native .so libraries; 16KB native-library alignment has no native payload to check.
- aapt2 dump badging / dump xmltree: exit 0; package/version/non-debuggable and MainActivity launcher assertions passed (release-badging.txt, release-manifest.txt).
- unzip -t: exit 0 (release-archive.log).
- Credential-pattern and exact private-password scan: passed (release-credential-scan.log). This is a scoped artifact scan, not a general security audit.
- shasum verification: existing debug APK unchanged (release-debug-preserved.log); release hash in RELEASE-SHA256SUMS. Inputs in release-source-sha256.txt.
- Standalone lint for release metadata: exit $LINT_EXIT (release-lint.log, release-lint.txt).
- GRADLE_USER_HOME=workspace/.gradle-home ./gradlew test lint assembleRelease --offline: exit $GRADLE_EXIT (release-gradle.log). Offline SDK build is independent of this result; Gradle success is not claimed if nonzero.

## Warnings / boundaries

Kotlin node recycle deprecation warnings retained for Android <33 compatibility. Lint findings are preserved unfiltered in release-lint.txt. The known sandbox restriction on Gradle cache-lock sockets may still prevent Gradle startup; see the actual log above. This script and Gradle use version 0.1.5 (6); the preserved debug artifact is unchanged.

No device installation, ADB, publish, upload, or Git push. Gesture dispatch can cancel a held touch; device behavior remains unverified and requires A52s runtime validation. The matching release certificate and higher version permit updating 0.1.4 while preserving saved settings. An installed debug build uses a different certificate and may require uninstalling first, which clears saved selections. Keep both private signing files secure and backed up privately for future updates. No secrets are embedded in this evidence.

Re-run: ./scripts/build-release-local.sh (requires the same local SDK and cached compiler/test artifacts; optional ANDROID_HOME / GRADLE_ARTIFACT_CACHE). Existing signing material is reused. Evidence is repeatable, but byte-identical APKs are not promised because ZIP timestamps can differ.
REPORT
cat artifacts/RELEASE-SHA256SUMS
printf 'Release APK: %s bytes; lint exit=%s; Gradle exit=%s\n' "$SIZE" "$LINT_EXIT" "$GRADLE_EXIT"
[ "$LINT_EXIT" -eq 0 ]
cp artifacts/BUILD-EVIDENCE-RELEASE.md artifacts/BUILD-EVIDENCE-0.1.5.md
