#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
PROJECT_ROOT=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
SOURCE="$PROJECT_ROOT/ddmlib/src/agent/java/me/newbieeming/uiagent/UiHierarchyAgent.java"
TARGET="$PROJECT_ROOT/ddmlib/src/main/resources/agent/ui-hierarchy-agent.dex"

if [ -n "${ANDROID_HOME:-}" ]; then
    SDK_ROOT="$ANDROID_HOME"
elif [ -n "${ANDROID_SDK_ROOT:-}" ]; then
    SDK_ROOT="$ANDROID_SDK_ROOT"
else
    SDK_ROOT="$HOME/Library/Android/sdk"
fi

ANDROID_JAR=$(find "$SDK_ROOT/platforms" -maxdepth 2 -type f -name android.jar 2>/dev/null \
    | sort -V | tail -n 1)
if [ -z "$ANDROID_JAR" ] || [ ! -f "$ANDROID_JAR" ]; then
    echo "Unable to locate android.jar under $SDK_ROOT/platforms" >&2
    exit 1
fi

D8=$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name d8 2>/dev/null \
    | sort -V | tail -n 1)
if [ -z "$D8" ] || [ ! -x "$D8" ]; then
    echo "Unable to locate d8 under $SDK_ROOT/build-tools" >&2
    exit 1
fi

BUILD_DIR=$(mktemp -d "${TMPDIR:-/tmp}/easyadb-ui-agent.XXXXXX")
cleanup() {
    rm -rf "$BUILD_DIR"
}
trap cleanup EXIT HUP INT TERM

mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$(dirname "$TARGET")"
javac --release 8 -g:none -classpath "$ANDROID_JAR" \
    -d "$BUILD_DIR/classes" "$SOURCE"
jar cf "$BUILD_DIR/agent.jar" -C "$BUILD_DIR/classes" .
"$D8" --min-api 21 --lib "$ANDROID_JAR" --output "$BUILD_DIR/dex" "$BUILD_DIR/agent.jar"
cp "$BUILD_DIR/dex/classes.dex" "$TARGET"
echo "Built $TARGET"
