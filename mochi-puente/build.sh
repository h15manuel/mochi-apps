#!/bin/sh
# Compila Mochi Puente (paquete com.mochi.puente) sin Gradle -> out/MochiPuente.apk
# Uso: SDK=<android-34.jar> BT=<carpeta build-tools 34> KS=<keystore mochi> KS_PASS=… KEY_ALIAS=… KEY_PASS=… sh build.sh
# Lo corre GitHub Actions (.github/workflows/mochi-puente.yml) con la llave «mochi» de los secretos.
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
rm -rf out && mkdir -p out/gen out/classes out/flat out/pack
mkdir -p assets
"$BT/aapt2" compile --dir res -o out/flat/res.zip
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml -A assets --java out/gen out/flat/res.zip
javac --release 8 -nowarn -encoding UTF-8 -Xlint:-options -cp "$SDK" -d out/classes $(find src out/gen -name '*.java')
[ -f out/classes/com/mochi/puente/Principal.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 31 --lib "$SDK" --output out/pack $(find out/classes -name '*.class')
cp out/res.apk out/u.apk
python3 -c "import zipfile;zipfile.ZipFile('out/u.apk','a',zipfile.ZIP_DEFLATED).write('out/pack/classes.dex','classes.dex')"
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/MochiPuente.apk out/a.apk
echo "OK -> $(pwd)/out/MochiPuente.apk"
