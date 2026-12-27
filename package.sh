#!/bin/bash
set -eu
sdk=.tools/android-6.0/android.jar
bt=.tools/android-15
mkdir -p build
apk=build/CharbsPhoto.apk
manifest=AndroidManifest.xml
extra=""
if [ "${1:-}" = test ]; then
    apk=build/Probe.apk
    extra=tests/Probe.java
    manifest=tests/AndroidManifest.xml
fi
tmp=$(mktemp -d "$PWD/build/compile.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
mkdir "$tmp/classes"
if [ "${1:-}" = release ]; then
    apk=build/CharbsPhoto-release.apk
    sed 's/android:debuggable="true"/android:debuggable="false"/' AndroidManifest.xml > "$tmp/AndroidManifest.xml"
    manifest="$tmp/AndroidManifest.xml"
fi
# javac needs bootstrap symbols for lambdas. R8 desugars these for Marshmallow.
jdk=$(java -XshowSettings:properties -version 2>&1 | awk '/java.home =/{print $3}')
(cd "$tmp" && jar xf "$jdk/jmods/java.base.jmod" classes/java/lang/invoke && mv classes bootstrap && mkdir classes)
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$sdk:$tmp/bootstrap" -cp 'build/libs/*' -d "$tmp/classes" src/photo/charbs/*.java $extra
jar cf "$tmp/app.jar" -C "$tmp/classes" .
java -cp "$bt/lib/d8.jar" com.android.tools.r8.R8 --min-api 23 --lib "$sdk" --pg-conf rules.pro --output "$tmp" "$tmp/app.jar" build/libs/*.jar
"$bt/aapt" package -f -S res -M "$manifest" -I "$sdk" -F "$tmp/raw.apk"
(cd "$tmp" && zip -q raw.apk classes*.dex)
zip -q "$tmp/raw.apk" LICENSE NOTICE.md licenses/*.txt
"$bt/zipalign" -f 4 "$tmp/raw.apk" "$tmp/aligned.apk"
key=.tools/debug.jks
password=pass:android
if [ "${1:-}" = release ]; then
    key=.tools/release.p12
    password=file:.tools/release.pass
    if [ ! -s "$key" ] || [ ! -s .tools/release.pass ]; then
        echo "Restore the release signing files first." >&2
        exit 1
    fi
elif [ ! -f "$key" ]; then
    keytool -genkeypair -keystore "$key" -storepass android -keypass android -alias frame -keyalg RSA -validity 10000 -dname CN=CharbsPhoto
fi
java -jar "$bt/lib/apksigner.jar" sign --ks "$key" --ks-pass "$password" --out "$apk" "$tmp/aligned.apk"
java -jar "$bt/lib/apksigner.jar" verify --verbose --min-sdk-version 23 "$apk"

if [ "${1:-}" = release ]; then
    "$bt/aapt" dump badging "$apk" > "$tmp/badging"
    if grep -q application-debuggable "$tmp/badging"; then exit 1; fi
    (cd build && shasum -a 256 CharbsPhoto-release.apk > SHA256SUMS)
fi
