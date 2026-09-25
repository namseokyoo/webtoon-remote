#!/bin/bash
# Offline fallback for environments where Gradle's local socket is prohibited.
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
CACHE="${GRADLE_ARTIFACT_CACHE:-$PWD/.gradle-home/caches/modules-2/files-2.1}"
BT="$SDK/build-tools/36.1.0"
OUT="$PWD/app/build/direct"
mkdir -p "$OUT" artifacts
jar_path() {
    local matches=("$CACHE/$1/$2/$3"/*/*.jar)
    if [ ! -f "${matches[0]}" ]; then echo "Missing cached artifact: $1:$2:$3" >&2; exit 1; fi
    printf '%s' "${matches[0]}"
}
STDLIB=$(jar_path org.jetbrains.kotlin kotlin-stdlib 2.2.20)
ANNOTATIONS=$(jar_path org.jetbrains annotations 13.0)
COMPILER="$(jar_path org.jetbrains.kotlin kotlin-compiler-embeddable 2.2.20):$STDLIB:$(jar_path org.jetbrains.kotlin kotlin-script-runtime 2.2.20):$(jar_path org.jetbrains.kotlin kotlin-reflect 1.6.10):$(jar_path org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.8.0):$ANNOTATIONS"
JUNIT=$(jar_path junit junit 4.13.2)
HAMCREST=$(jar_path org.hamcrest hamcrest-core 1.3)
ANDROID="$SDK/platforms/android-36/android.jar"
java -cp "$COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$ANDROID:$STDLIB:$ANNOTATIONS" -d "$OUT/app.jar" app/src/main/java/dev/personal/webtoonremote/*.kt
java -cp "$COMPILER" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$OUT/app.jar:$STDLIB:$JUNIT" -d "$OUT/tests.jar" app/src/test/java/dev/personal/webtoonremote/*.kt
java -cp "$OUT/app.jar:$OUT/tests.jar:$STDLIB:$JUNIT:$HAMCREST" org.junit.runner.JUnitCore dev.personal.webtoonremote.RemoteLogicTest dev.personal.webtoonremote.RemoteSettingsTest dev.personal.webtoonremote.LaunchInitializationTest
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/resources.zip"
sed -e 's/<manifest /<manifest package="dev.personal.webtoonremote" /' -e 's/<application /<application android:debuggable="true" /' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/unsigned.apk" --manifest "$OUT/AndroidManifest.xml" -I "$ANDROID" --min-sdk-version 26 --target-sdk-version 36 --version-code 1 --version-name 0.1.0 "$OUT/resources.zip"
mkdir -p "$OUT/dex"
"$BT/d8" --lib "$ANDROID" --min-api 26 --output "$OUT/dex" "$OUT/app.jar" "$STDLIB" "$ANNOTATIONS"
(cd "$OUT/dex" && zip -q -u "$OUT/unsigned.apk" classes*.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
    keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android --key-pass pass:android --out artifacts/webtoon-remote-debug.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs artifacts/webtoon-remote-debug.apk
"$BT/aapt2" dump badging artifacts/webtoon-remote-debug.apk
wc -c artifacts/webtoon-remote-debug.apk
shasum -a 256 artifacts/webtoon-remote-debug.apk
