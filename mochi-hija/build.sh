#!/bin/sh
# Compila Mochi Hija sin Gradle (aapt2 + javac + R8 + apksigner).
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore> sh build.sh
# Variables opcionales: KS_PASS, KEY_ALIAS, KEY_PASS (por defecto: android / casita / android)
#
# BouncyCastle (solo para el J-PAKE de la vinculación) se baja de Maven Central y se comprueba su SHA-256.
# R8 deja en el APK únicamente las clases de BouncyCastle que se usan; el resto del código queda intacto
# (sin ofuscar ni optimizar, igual que con d8).
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
BC_VER=1.78.1
# SHA-256 del JAR oficial de Maven Central (fijado en la primera compilación de GitHub Actions)
BC_SHA256="${BC_SHA256:-add5915e6acfc6ab5836e1fd8a5e21c6488536a8c1f21f386eeb3bf280b702d7}"
BC="libs/bcprov-jdk18on-$BC_VER.jar"
if [ ! -f "$BC" ]; then
  curl -fsSL -o "$BC" "https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk18on/$BC_VER/bcprov-jdk18on-$BC_VER.jar"
fi
GOT=$(sha256sum "$BC" | cut -d' ' -f1)
echo "bcprov $BC_VER sha256: $GOT"
if [ -n "$BC_SHA256" ] && [ "$GOT" != "$BC_SHA256" ]; then echo "ERROR: BouncyCastle no coincide con el SHA-256 esperado"; rm -f "$BC"; exit 1; fi
LIBS="libs/api.jar libs/provider.jar libs/aidl.jar libs/shared.jar $BC"
rm -rf out && mkdir -p out/gen out/classes out/flat out/dex
"$BT/aapt2" compile --dir res -o out/flat/res.zip
"$BT/aapt2" link -o out/res.apk -I "$SDK" --manifest AndroidManifest.xml -A assets --java out/gen out/flat/res.zip
javac --release 8 -nowarn -encoding UTF-8 -cp "$SDK:$(echo $LIBS | tr ' ' ':')" -d out/classes $(find src out/gen -name '*.java')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 30 --lib "$SDK" --pg-conf proguard.pro \
  --output out/dex $(find out/classes -name '*.class') $LIBS
ls out/dex
cp out/res.apk out/u.apk
(cd out/dex && zip -q ../u.apk classes*.dex)
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out out/Hija.apk out/a.apk
ls -la out/Hija.apk
