#!/bin/sh
# Pruebas de la vinculación (Java puro, sin Android). También revisa que las dos apps tengan el mismo Vinculo.java.
set -e
cd "$(dirname "$0")/../.."
A=mochi-hija/src/com/mochi/twitch/tele/Vinculo.java; B=mochi-tv/app/src/main/java/com/mochi/twitch/Vinculo.java
[ "$(tail -n +2 "$A" | sha256sum)" = "$(tail -n +2 "$B" | sha256sum)" ] || { echo "Vinculo.java no es igual en las dos apps"; exit 1; }
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
javac -encoding UTF-8 -d "$T" "$A" pruebas/vinculo/Pruebas.java
java -cp "$T" com.mochi.twitch.tele.Pruebas
