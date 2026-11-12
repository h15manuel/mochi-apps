#!/bin/sh
# build.sh original con rutas de este entorno. Uso: build-mochi.sh <dir> <Nombre> <minapi> <claseCheck> [libs]
set -e
D=$1; N=$2; MIN=$3; CHK=$4; LIBS=$5
SDK=/root/build/tools/android-34.jar; R8=/root/build/tools/r8.jar; KS=${KS:-"/sdcard/Documents/Claude Code/mochi twitch/firma/debug.keystore"}
cd $D
rm -rf out && mkdir -p out/gen out/classes out/flat
aapt2 compile --dir res -o out/flat/res.zip
aapt2 link -o out/res.apk -I $SDK --manifest AndroidManifest.xml -A assets --java out/gen out/flat/res.zip
CP=$SDK; [ -n "$LIBS" ] && CP=$SDK:$(echo $LIBS | tr ' ' ':')
javac --release 8 -nowarn -encoding UTF-8 -cp $CP -d out/classes $(find src out/gen -name '*.java') 2>&1 | grep -vE "^warning|^Note|options|^[0-9]+ warning" || true
ls out/classes/$CHK.class >/dev/null
java -cp $R8 com.android.tools.r8.D8 --release --min-api $MIN --lib $SDK --output out $(find out/classes -name "*.class") $LIBS
cp out/res.apk out/u.apk
python3 -I -c "import zipfile;z=zipfile.ZipFile(\"out/u.apk\",\"a\",zipfile.ZIP_DEFLATED);z.write(\"out/classes.dex\",\"classes.dex\");z.close()"
zipalign -f 4 out/u.apk out/a.apk
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out out/$N.apk out/a.apk
ls -la out/$N.apk
