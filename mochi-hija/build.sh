#!/bin/sh
set -e
cd /root/hija
SDK=/root/sdk-extra/android-35.jar
LIBS=/root/hija-tools/api.jar:/root/hija-tools/provider.jar:/root/hija-tools/aidl.jar:/root/hija-tools/shared.jar
rm -rf out && mkdir -p out/gen out/classes out/flat
aapt2 compile --dir res -o out/flat/res.zip
aapt2 link -o out/res.apk -I /root/sdk-extra/android-31.jar --manifest AndroidManifest.xml -A assets --java out/gen out/flat/res.zip
javac --release 8 -nowarn -encoding UTF-8 -cp $SDK:$LIBS -d out/classes $(find src out/gen -name '*.java') 2>&1 | grep -vE "^warning|^Note|options|^[0-9]+ warning" || true
ls out/classes/com/casita/hija/HijaService.class >/dev/null
java -cp /root/m3u_tools/r8-8.5.35.jar com.android.tools.r8.D8 --release --min-api 30 --lib $SDK --output out $(find out/classes -name "*.class") /root/hija-tools/api.jar /root/hija-tools/provider.jar /root/hija-tools/aidl.jar /root/hija-tools/shared.jar
cp out/res.apk out/u.apk
(cd out && zip -q u.apk classes.dex)
zipalign -f 4 out/u.apk out/a.apk
apksigner sign --ks /root/panel/debug.keystore --ks-pass pass:android --key-pass pass:android --out out/Hija.apk out/a.apk
ls -la out/Hija.apk
