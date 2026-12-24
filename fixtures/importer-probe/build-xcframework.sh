#!/usr/bin/env bash
# Build a real iOS simulator static framework from the controlled Objective-C fixture.
set -euo pipefail

root="$(cd "$(dirname "$0")" && pwd)"
if [[ $# != 1 ]]; then
    echo 'Usage: build-xcframework.sh NEW_OUTPUT_DIRECTORY' >&2
    exit 2
fi
mkdir -p "$(dirname "$1")"
mkdir "$1"
output="$(cd "$1" && pwd)"
framework="$output/BridgeSample.framework"
mkdir -p "$framework/Headers" "$framework/Modules"
cp "$root/baseline/BridgeSample.h" "$framework/Headers/BridgeSample.h"
cat > "$framework/Modules/module.modulemap" <<'MAP'
framework module BridgeSample {
    umbrella header "BridgeSample.h"
    export *
}
MAP
cat > "$framework/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
    <key>CFBundleExecutable</key><string>BridgeSample</string>
    <key>CFBundleIdentifier</key><string>io.bridgeguard.probe</string>
    <key>CFBundleName</key><string>BridgeSample</string>
    <key>CFBundlePackageType</key><string>FMWK</string>
    <key>CFBundleVersion</key><string>1</string>
    <key>CFBundleShortVersionString</key><string>1.0</string>
    <key>CFBundleSupportedPlatforms</key><array><string>iPhoneSimulator</string></array>
    <key>DTPlatformName</key><string>iphonesimulator</string>
</dict></plist>
PLIST
sdk="$(xcrun --sdk iphonesimulator --show-sdk-path)"
set -x
xcrun --sdk iphonesimulator clang -target arm64-apple-ios15.0-simulator -isysroot "$sdk" \
    -fobjc-arc -I "$framework/Headers" -c "$root/BridgeSample.m" -o "$output/BridgeSample.o"
xcrun --sdk iphonesimulator libtool -static -o "$framework/BridgeSample" "$output/BridgeSample.o"
xcodebuild -create-xcframework -framework "$framework" -output "$output/BridgeSample.xcframework"
plutil -p "$output/BridgeSample.xcframework/Info.plist"
