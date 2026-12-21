#!/bin/sh
# Prueba del cifrado de la depuración inalámbrica (Java puro, sin Android): una «tele» de mentira que hace lo mismo que adbd.
set -e
cd "$(dirname "$0")/../.."
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
javac -encoding UTF-8 -d "$T" mochi-hija/src/com/mochi/twitch/tele/AdbTls.java pruebas/inalambrica/PruebasTls.java
java -cp "$T" com.mochi.twitch.tele.PruebasTls
