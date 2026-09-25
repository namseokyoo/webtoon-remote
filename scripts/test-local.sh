#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
CACHE="${GRADLE_ARTIFACT_CACHE:-$PWD/.gradle-home/caches/modules-2/files-2.1}"
OUT="$PWD/app/build/test-direct"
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
