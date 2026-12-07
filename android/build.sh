#!/usr/bin/env bash
# Собирает APK «Telegram» без Gradle: aapt2 → javac → d8 → zipalign → apksigner
set -euo pipefail
A=$(cd "$(dirname "$0")" && pwd)
SDK=$(nix build --impure --no-link --print-out-paths --expr "(import $A/sdk.nix).sdk")/libexec/android-sdk
BT=$SDK/build-tools/34.0.0
JAR=$SDK/platforms/android-34/android.jar
JDK=$(nix build --no-link --print-out-paths nixpkgs#jdk17)
KEY=${KEY:-$HOME/.local/share/telegram-guard-android}
B=$A/build; rm -rf "$B"; mkdir -p "$B/res" "$B/classes" "$B/dex"

"$BT/aapt2" compile --dir "$A/res" -o "$B/res.zip"
"$BT/aapt2" link -o "$B/unsigned.apk" -I "$JAR" --manifest "$A/AndroidManifest.xml" "$B/res.zip" --java "$B/gen" --auto-add-overlay
"$JDK/bin/javac" -source 8 -target 8 -bootclasspath "$JAR" -classpath "$JAR" -d "$B/classes" \
  $(find "$A/src" "$B/gen" -name '*.java') 2>&1 | grep -v "warning: \[options\]" || true
"$BT/d8" --min-api 29 --lib "$JAR" --output "$B/dex" $(find "$B/classes" -name '*.class')
(cd "$B/dex" && zip -q -j "$B/unsigned.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$B/unsigned.apk" "$B/aligned.apk"

mkdir -p "$KEY"
if [ ! -f "$KEY/release.jks" ]; then
  head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' > "$KEY/pass"
  chmod 600 "$KEY/pass"
  "$JDK/bin/keytool" -genkeypair -keystore "$KEY/release.jks" -storepass "$(cat "$KEY/pass")" \
    -alias tg -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=Telegram guard" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEY/release.jks" --ks-pass "file:$KEY/pass" --ks-key-alias tg \
  --out "$A/telegram-guard.apk" "$B/aligned.apk"
"$BT/apksigner" verify "$A/telegram-guard.apk" && echo "✓ $A/telegram-guard.apk"
