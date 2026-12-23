#!/bin/bash
# Build FreeTunes APK on-device with native aarch64 Android tools.
set -e
export PATH=/data/data/ai.antigem/files/usr/bin:$PATH
export JAVA_HOME=/data/user/0/ai.antigem/files/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME="$HOME/android-sdk"

cd "$(dirname "$0")"
BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/obj" "$BUILD/gen" "$BUILD/compiled" "$BUILD/apk"
JAR="$ANDROID_HOME/platforms/android-35/android.jar"

aapt2 compile --dir res -o "$BUILD/compiled"
aapt2 link -o "$BUILD/apk/base.apk" -I "$JAR" --manifest AndroidManifest.xml \
    --java "$BUILD/gen" --auto-add-overlay "$BUILD/compiled"/*.flat
javac -source 17 -target 17 -cp "$JAR" -d "$BUILD/obj" $(find src "$BUILD/gen" -name '*.java')
d8 --min-api 26 --lib "$JAR" --output "$BUILD/apk" "$BUILD/obj"/com/antigem/freetunes/*.class
(cd "$BUILD/apk" && aapt add base.apk classes.dex)

if [ ! -f freetunes.jks ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore freetunes.jks -alias freetunes \
        -keyalg RSA -keysize 2048 -validity 10000 -storepass freetunes123 \
        -keypass freetunes123 -dname "CN=FreeTunes, O=Antigem, C=US"
fi

zipalign -f 4 "$BUILD/apk/base.apk" "$BUILD/apk/aligned.apk"
apksigner sign --ks freetunes.jks --ks-pass pass:freetunes123 \
    --key-pass pass:freetunes123 --out FreeTunes.apk "$BUILD/apk/aligned.apk"
apksigner verify FreeTunes.apk
if [ -d /sdcard/Download ]; then
    cp FreeTunes.apk /sdcard/Download/FreeTunes.apk
fi
echo "Built: $(pwd)/FreeTunes.apk"
