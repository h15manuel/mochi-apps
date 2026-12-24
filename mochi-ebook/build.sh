#!/bin/sh
# Compila Mochi Ebook (paquete com.mochi.ebook) sin Gradle -> out/Ebook.apk y out/Ebook-sin-barra.apk
# Uso: SDK=<android.jar> BT=<carpeta build-tools> KS=<keystore casita> sh build.sh
# Opcionales: BUILD (versionCode = número de compilación, por defecto 1), KS_PASS, KEY_ALIAS, KEY_PASS.
# Ebook-sin-barra.apk es igual pero sin el proveedor com.xrz.LauncherProvider (barra de Bigme), por si
# Android rechaza la instalación con INSTALL_FAILED_CONFLICTING_PROVIDER.
set -e
cd "$(dirname "$0")"
: "${SDK:?falta SDK=ruta a android.jar}"; : "${BT:?falta BT=carpeta de build-tools}"; : "${KS:?falta KS=keystore}"
BUILD="${BUILD:-1}"
rm -rf out && mkdir -p out/gen out/classes out/pack out/sin-barra
# aapt exige que el archivo se llame AndroidManifest.xml: la variante va en su propia carpeta.
sed '/<!-- barra-bigme/,/<!-- \/barra-bigme -->/d' AndroidManifest.xml > out/sin-barra/AndroidManifest.xml
grep -q "com.xrz.LauncherProvider" out/sin-barra/AndroidManifest.xml && { echo "ERROR: la variante sin barra quedó con el proveedor"; exit 1; }

"$BT/aapt" package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$SDK" -F out/res.apk \
  --version-code "$BUILD" --replace-version
javac --release 8 -nowarn -encoding UTF-8 -Xlint:-options -cp "$SDK" -d out/classes $(find src out/gen -name '*.java')
[ -f out/classes/com/mochi/ebook/HomeActivity.class ] || { echo "ERROR de compilación"; exit 1; }
"$BT/d8" --release --min-api 30 --lib "$SDK" --output out/pack $(find out/classes -name '*.class')

pack() { # $1 manifiesto, $2 apk de salida
  "$BT/aapt" package -f -M "$1" -S res -I "$SDK" -F out/r.apk --version-code "$BUILD" --replace-version
  cp out/r.apk out/u.apk
  python3 -c "import zipfile;zipfile.ZipFile('out/u.apk','a',zipfile.ZIP_DEFLATED).write('out/pack/classes.dex','classes.dex')"
  "$BT/zipalign" -f 4 out/u.apk out/a.apk
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:${KS_PASS:?falta KS_PASS}" --ks-key-alias "${KEY_ALIAS:?falta KEY_ALIAS}" --key-pass "pass:${KEY_PASS:?falta KEY_PASS}" --out "$2" out/a.apk
  # Requisito: sin permiso de INTERNET.
  if "$BT/aapt" dump permissions "$2" | grep -q "android.permission.INTERNET"; then
    echo "ERROR: $2 pide INTERNET y no debe"; exit 1
  fi
  "$BT/aapt" dump badging "$2" | grep -E "^package:" || true
  echo "OK -> $(pwd)/$2 ($(du -h "$2" | cut -f1))"
}
pack AndroidManifest.xml out/Ebook.apk
pack out/sin-barra/AndroidManifest.xml out/Ebook-sin-barra.apk
