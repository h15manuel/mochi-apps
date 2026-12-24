#!/bin/sh
# Compila la app de prueba «atacante» (solo para pruebas de seguridad; firmada con una llave de prueba, nunca con mochi).
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK}"; : "${BT:?falta BT}"
rm -rf out && mkdir -p out/classes out/dex
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml
javac --release 8 -nowarn -encoding UTF-8 -cp "$SDK" -d out/classes $(find src -name '*.java')
"$BT/d8" --min-api 30 --lib "$SDK" --output out/dex $(find out/classes -name '*.class')
cp out/res.apk out/u.apk && (cd out/dex && zip -q ../u.apk classes.dex)
"$BT/zipalign" -f 4 out/u.apk out/a.apk
keytool -genkeypair -keystore out/prueba.jks -storepass prueba -keypass prueba -alias prueba -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Prueba atacante" >/dev/null 2>&1
"$BT/apksigner" sign --ks out/prueba.jks --ks-pass pass:prueba --key-pass pass:prueba --out out/Atacante.apk out/a.apk
ls -la out/Atacante.apk
