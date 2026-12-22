#!/bin/sh
# Pruebas de «Actualizar» en Mochi Hija: qué versión se ofrece y qué cuenta (Java puro, sin Android).
set -e
cd "$(dirname "$0")/../.."
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
javac -encoding UTF-8 -d "$T" mochi-hija/src/com/mochi/twitch/tele/Versiones.java pruebas/versiones/PruebasVersiones.java
java -cp "$T" com.mochi.twitch.tele.PruebasVersiones
