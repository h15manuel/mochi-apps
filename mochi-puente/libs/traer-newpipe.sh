#!/bin/sh
# Mochi Puente 1.7 (módulo Parlante): compila NewPipe Extractor desde su código (versión fija) y deja sus .jar, con todas
# sus dependencias, en mochi-puente/libs/jar/. Lo corre GitHub Actions antes de build.sh (con caché por versión).
# NewPipe Extractor: https://github.com/TeamNewPipe/NewPipeExtractor (GPLv3). Se usa para sacar la dirección directa del
# audio de una canción (Opus 251 / AAC 140) y mandársela al parlante.
set -e
V="${NEWPIPE_VERSION:-v0.27.2}"
DEST="$(cd "$(dirname "$0")" && pwd)/jar"
if [ -f "$DEST/.listo-$V" ]; then echo "NewPipe $V ya está en libs/jar"; exit 0; fi
rm -rf "$DEST" && mkdir -p "$DEST"
TMP=$(mktemp -d)
# 1.7.4: se baja el commit EXACTO de esa versión (una etiqueta se puede mover); si no calza, no se compila
SHA="${NEWPIPE_SHA:-e76654f392ba369199e9bbbed4fcd846cfc3b10d}"
git init -q "$TMP/npe"
git -C "$TMP/npe" fetch -q --depth 1 https://github.com/TeamNewPipe/NewPipeExtractor.git "$SHA"
git -C "$TMP/npe" checkout -q FETCH_HEAD
[ "$(git -C "$TMP/npe" rev-parse HEAD)" = "$SHA" ] || { echo "ERROR: NewPipe no calza con el commit esperado"; exit 1; }
# tarea extra (sin tocar su código): copia el .jar del extractor y todo su runtimeClasspath
cat > "$TMP/copiar.gradle" <<'EOF'
allprojects {
    afterEvaluate { p ->
        if (p.path == ':extractor') {
            p.tasks.register('copiarDeps', Copy) {
                dependsOn p.tasks.named('jar')
                from p.configurations.runtimeClasspath
                from p.tasks.named('jar')
                into System.getenv('DEST')
            }
        }
    }
}
EOF
(cd "$TMP/npe" && DEST="$DEST" ./gradlew -q --no-daemon -I "$TMP/copiar.gradle" :extractor:copiarDeps -x javadoc)
rm -f "$DEST"/jsr305-*.jar   # solo anotaciones, no hacen falta en el celular
touch "$DEST/.listo-$V"
rm -rf "$TMP"
echo "NewPipe $V listo:"; ls -la "$DEST" | awk 'NR>1 {print $5, $9}'
