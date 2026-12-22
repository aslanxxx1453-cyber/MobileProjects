#!/bin/bash
# Gerekenler (Ubuntu): aapt apksigner zipalign dalvik-exchange libandroid-23-java android-framework-res, JDK
set -e; cd "$(dirname "$0")"; export LC_ALL=C.UTF-8; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
# İmza parolası: IMZA_PAROLA ortam değişkeni ya da git'e girmeyen imza.parola dosyası
if [ -z "${IMZA_PAROLA:-}" ] && [ -f imza.parola ]; then IMZA_PAROLA=$(tr -d '\r\n' < imza.parola); fi
[ -n "${IMZA_PAROLA:-}" ] || { echo "IMZA_PAROLA tanımlı değil ve imza.parola dosyası yok" >&2; exit 1; }; export IMZA_PAROLA
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar; FR=/usr/share/android-framework-res/framework-res.apk
rm -rf build/{gen,cls,classes.dex,u.apk,a.apk}; mkdir -p build/{gen,cls,stub}
javac -nowarn --release 8 -d build/stub $(find stubs -name '*.java')
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I $FR -0 arsc -F build/u.apk
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJ -classpath build/stub -d build/cls $(find src build/gen -name '*.java') 2>&1 | grep -v -E '^(warning|Note)|^[0-9]+ warning' || true
test -f build/cls/tr/dosyagezgini/app/MainActivity.class
dalvik-exchange --dex --min-sdk-version=23 --output=build/classes.dex build/cls
(cd build && aapt add u.apk classes.dex >/dev/null)
zipalign -f -p 4 build/u.apk build/a.apk
[ -f imza.jks ] || keytool -genkeypair -keystore imza.jks -storepass:env IMZA_PAROLA -keypass:env IMZA_PAROLA -alias app -keyalg RSA -keysize 2048 -validity 12000 -dname "CN=Dosya Gezgini"
apksigner sign --ks imza.jks --ks-pass env:IMZA_PAROLA --min-sdk-version 23 --out DosyaGezgini.apk build/a.apk
apksigner verify -v --min-sdk-version 23 DosyaGezgini.apk | grep -E 'Verif'
