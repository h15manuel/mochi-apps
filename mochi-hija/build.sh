#!/bin/sh
# Compila Mochi Hija sin Gradle (aapt2 + javac + d8 + apksigner).
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore> sh build.sh
# Variables opcionales: KS_PASS, KEY_ALIAS, KEY_PASS (por defecto: android / casita / android)
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
LIBS="libs/api.jar libs/provider.jar libs/aidl.jar libs/shared.jar"
rm -rf out && mkdir -p out/gen out/classes out/flat
"$BT/aapt2" compile --dir res -o out/flat/res.zip
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml -A assets --java out/gen out/flat/res.zip
javac --release 8 -nowarn -encoding UTF-8 -cp "$SDK:$(echo $LIBS | tr ' ' ':')" -d out/classes $(find src out/gen -name '*.java')
"$BT/d8" --release --min-api 30 --lib "$SDK" --output out $(find out/classes -name '*.class') $LIBS
cp out/res.apk out/u.apk
(cd out && zip -q u.apk classes.dex)
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:-android}" --ks-key-alias "${KEY_ALIAS:-casita}" --key-pass "pass:${KEY_PASS:-android}" --out out/Hija.apk out/a.apk
ls -la out/Hija.apk
