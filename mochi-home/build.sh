#!/bin/sh
# Compila Mochi Home (paquete com.mochi.home) sin Gradle -> out/Panel.apk
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore casita> sh build.sh
# Variables opcionales: KS_PASS, KEY_ALIAS, KEY_PASS (por defecto: android / casita / android)
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
rm -rf out && mkdir -p out/gen out/classes out/pack
"$BT/aapt" package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$SDK" -F out/res.apk
javac --release 8 -nowarn -encoding UTF-8 -cp "$SDK" -d out/classes $(find src out/gen -name '*.java') 2>&1 | grep -vE "^warning|^Note|options|^[0-9]+ warning" || true
[ -f out/classes/com/mochi/home/PanelActivity.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 23 --lib "$SDK" --output out/pack $(find out/classes -name '*.class')
cp out/res.apk out/u.apk
python3 -c "import zipfile;zipfile.ZipFile('out/u.apk','a',zipfile.ZIP_DEFLATED).write('out/pack/classes.dex','classes.dex')"
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/Panel.apk out/a.apk
echo "OK -> $(pwd)/out/Panel.apk ($(du -h out/Panel.apk | cut -f1))"
