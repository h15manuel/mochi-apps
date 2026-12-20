#!/usr/bin/env bash
# Deja Mochi Puente funcionando de una vez: secretos en GitHub, conector en Cloudflare,
# app instalada y configurada por ADB. Lo corre NACHO (no Claude): pide las claves de
# Cloudflare sin mostrarlas y nunca las imprime.
#
# Uso, dentro del Ubuntu de Termux (proot-distro login ubuntu), con ADB ya conectado:
#   bash configurar.sh
set -euo pipefail

REPO="h15manuel/mochi-apps"
RAMA="${RAMA:-claude/mochi-puente}"
PAQUETE="com.mochi.puente"

ok()   { printf '\033[1;32m✓ %s\033[0m\n' "$1"; }
paso() { printf '\n\033[1;35m» %s\033[0m\n' "$1"; }
mal()  { printf '\033[1;31m✗ %s\033[0m\n' "$1"; exit 1; }
azar() { head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n'; }

paso "Revisando herramientas"
command -v gh  >/dev/null || mal "Falta gh (apt install gh)"
command -v adb >/dev/null || mal "Falta adb (apt install adb)"
command -v curl >/dev/null || mal "Falta curl"
gh auth status >/dev/null 2>&1 || { echo "Inicia sesión en GitHub:"; gh auth login; }
adb get-state >/dev/null 2>&1 || mal "ADB no está conectado. Usa: adb pair … y adb connect 127.0.0.1:PUERTO"
ok "gh, adb y curl listos"

paso "Claves de Cloudflare (no se muestran al escribir)"
echo "Crea el token en dash.cloudflare.com › My Profile › API Tokens › Create Token › «Edit Cloudflare Workers»."
read -r -s -p "Pega el token de Cloudflare: " CF_TOKEN; echo
read -r -s -p "Pega tu Account ID de Cloudflare: " CF_CUENTA; echo
[ ${#CF_TOKEN} -ge 20 ] || mal "Ese token parece incompleto"
[ ${#CF_CUENTA} -ge 20 ] || mal "Ese Account ID parece incompleto"

# Dirección del Worker: https://mochi-puente.<subdominio>.workers.dev
SUB=$(curl -fsS -H "Authorization: Bearer $CF_TOKEN" "https://api.cloudflare.com/client/v4/accounts/$CF_CUENTA/workers/subdomain" \
  | grep -o '"subdomain":"[^"]*"' | cut -d'"' -f4 || true)
[ -n "$SUB" ] || mal "Cloudflare no aceptó el token o la cuenta (o falta elegir tu subdominio workers.dev en el panel de Workers)"
BASE="https://mochi-puente.$SUB.workers.dev"
ok "Cuenta de Cloudflare OK"

paso "Guardando secretos en GitHub"
MCP_KEY=$(azar); PHONE_KEY=$(azar)
printf '%s' "$CF_TOKEN"  | gh secret set CLOUDFLARE_API_TOKEN   -R "$REPO" >/dev/null
printf '%s' "$CF_CUENTA" | gh secret set CLOUDFLARE_ACCOUNT_ID  -R "$REPO" >/dev/null
printf '%s' "$MCP_KEY"   | gh secret set MOCHI_PUENTE_MCP_KEY   -R "$REPO" >/dev/null
printf '%s' "$PHONE_KEY" | gh secret set MOCHI_PUENTE_PHONE_KEY -R "$REPO" >/dev/null
unset CF_TOKEN CF_CUENTA
ok "4 secretos guardados"

paso "Publicando el conector en Cloudflare (1-2 minutos)"
RUN=$(gh run list -R "$REPO" -w mochi-puente-worker.yml -b "$RAMA" -L 1 --json databaseId -q '.[0].databaseId')
[ -n "$RUN" ] || mal "No encontré el workflow del conector en la rama $RAMA"
gh run rerun "$RUN" -R "$REPO" >/dev/null
sleep 10
gh run watch "$RUN" -R "$REPO" --exit-status >/dev/null || mal "Falló la publicación. Revisa Actions › «Mochi Puente (conector en Cloudflare)»"
curl -fsS "$BASE/" | grep -q "Mochi Puente" || mal "El conector no responde en $BASE"
ok "Conector en línea"

paso "Instalando la app"
TAG=$(gh release list -R "$REPO" -L 50 --json tagName -q '[.[] | select(.tagName | startswith("mochi-puente-") or startswith("prueba-mochi-puente-"))][0].tagName')
[ -n "$TAG" ] || mal "No encontré una release de Mochi Puente"
TMP=$(mktemp -d)
gh release download "$TAG" -R "$REPO" -p '*.apk' -D "$TMP" >/dev/null
adb install -r "$TMP"/*.apk >/dev/null || mal "No se pudo instalar el APK"
rm -rf "$TMP"
ok "Instalada ($TAG)"

paso "Configurando la app (la clave va directo a la bóveda del celular)"
adb shell am start -n "$PAQUETE/.Principal" >/dev/null
sleep 2
adb shell am broadcast -n "$PAQUETE/.Configurar" --es conector "$BASE" --es clave_celular "$PHONE_KEY" --ez encender true | grep -o 'data="[^"]*"' || true
unset PHONE_KEY

paso "Dirección para Claude"
ARCHIVO="$(mktemp)"
printf '%s\n' "$BASE/mcp/$MCP_KEY" > "$ARCHIVO"
adb push "$ARCHIVO" /sdcard/Download/mochi-puente-conector.txt >/dev/null
rm -f "$ARCHIVO"; unset MCP_KEY
ok "Guardé la dirección en Descargas › mochi-puente-conector.txt"

cat <<EOF

Falta (a mano, 2 minutos):
  1. En la app Claude: Ajustes › Conectores › Agregar conector personalizado.
     Nombre: Mochi Puente. Dirección: la que está en Descargas › mochi-puente-conector.txt
     Después borra ese archivo.
  2. En Mochy: Integración de dispositivos › Añadir dispositivo. En Mochi Puente toca
     el módulo Mochy Music y escribe el código de 6 dígitos.
  3. En Mochi Puente, activa los permisos que falten.
Listo: dile a Claude «¿qué suena?» o «ponme algo de Ado».
EOF
