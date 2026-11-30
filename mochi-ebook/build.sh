#!/bin/sh
# Compila Mochi Ebook (paquete com.casita.ebook) sin Gradle -> out/Ebook.apk
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore casita> sh build.sh
# Opcionales: BUILD (versionCode = número de compilación, por defecto 1), KS_PASS, KEY_ALIAS, KEY_PASS.
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
BUILD="${BUILD:-1}"
rm -rf out && mkdir -p out/gen out/classes out/pack
"$BT/aapt" package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$SDK" -F out/res.apk \
  --version-code "$BUILD" --replace-version
javac --release 8 -nowarn -encoding UTF-8 -Xlint:-options -cp "$SDK" -d out/classes $(find src out/gen -name '*.java')
[ -f out/classes/com/casita/ebook/HomeActivity.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 30 --lib "$SDK" --output out/pack $(find out/classes -name '*.class')
cp out/res.apk out/u.apk
python3 -c "import zipfile;zipfile.ZipFile('out/u.apk','a',zipfile.ZIP_DEFLATED).write('out/pack/classes.dex','classes.dex')"
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:-android}" --ks-key-alias "${KEY_ALIAS:-casita}" --key-pass "pass:${KEY_PASS:-android}" --out out/Ebook.apk out/a.apk
# Requisito: sin permiso de INTERNET.
if "$BT/aapt" dump permissions out/Ebook.apk | grep -q "android.permission.INTERNET"; then
  echo "ERROR: la APK pide INTERNET y no debe"; exit 1
fi
"$BT/aapt" dump badging out/Ebook.apk | grep -E "^package:" || true
echo "OK -> $(pwd)/out/Ebook.apk ($(du -h out/Ebook.apk | cut -f1))"
