#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
TASK_ROOT="$PWD"
VERSION_CODE="${LINT_VERSION_CODE:-1}"
VERSION_NAME="${LINT_VERSION_NAME:-0.1.0}"
CLASSES="${LINT_CLASSES:-$TASK_ROOT/app/build/direct/app.jar}"
REPORT="${LINT_REPORT:-$TASK_ROOT/artifacts/direct-lint.txt}"
LINT_PROJECT=$(mktemp -d /private/tmp/webtoon-lint.XXXXXX)
mkdir -p "$LINT_PROJECT/src" "$LINT_PROJECT/res" "$TASK_ROOT/.gradle-home/android"
cp -R app/src/main/java/. "$LINT_PROJECT/src/"
cp -R app/src/main/res/. "$LINT_PROJECT/res/"
sed -e "s/<manifest /<manifest package=\"dev.personal.webtoonremote\" android:versionCode=\"$VERSION_CODE\" android:versionName=\"$VERSION_NAME\" /" -e 's/<uses-permission /<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36" \/><uses-permission /' app/src/main/AndroidManifest.xml > "$LINT_PROJECT/AndroidManifest.xml"
printf '%s\n' 'target=android-36' > "$LINT_PROJECT/project.properties"
JAVA_TOOL_OPTIONS="-Duser.home=$TASK_ROOT/.gradle-home" ANDROID_SDK_CACHE_DIR="$TASK_ROOT/.gradle-home/android" "$SDK/cmdline-tools/latest/bin/lint" --exitcode --sdk-home "$SDK" --sources "$LINT_PROJECT/src" --classpath "$CLASSES" --text "$REPORT" "$LINT_PROJECT"
