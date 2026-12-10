#!/usr/bin/env bash
# Jornada Local · Keycloak sobre JVM, sin Docker.
# Usa la distribucion oficial publicada en Maven Central (Apache-2.0), que es
# alcanzable desde entornos donde keycloak.org esta bloqueado. Ver D-010.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SECRETS="$ROOT/infra/secrets"
KC_VERSION="${KC_VERSION:-26.8.2}"
KC_HOME="${KC_HOME:-${TMPDIR:-/tmp}/keycloak-$KC_VERSION}"
KC_PORT="${KC_PORT:-8081}"
KC_HOST="${KC_HOST:-127.0.0.1}"
KC_URL="http://$KC_HOST:$KC_PORT"
REALM="jornada"
CLIENT="jornada-bff"

gen_secret() { head -c 24 /dev/urandom | base64 | tr -d '/+=' | head -c 24; }

ensure_secrets() {
  mkdir -p "$SECRETS"; chmod 700 "$SECRETS"
  if [[ ! -f "$SECRETS/keycloak.env" ]]; then
    cat > "$SECRETS/keycloak.env" <<EOF
# Generado localmente $(date -Iseconds). Ignorado por Git. No versionar.
KC_BOOTSTRAP_ADMIN_USERNAME=admin
KC_BOOTSTRAP_ADMIN_PASSWORD=$(gen_secret)
EOF
    chmod 600 "$SECRETS/keycloak.env"
    echo "secretos de Keycloak generados en infra/secrets/keycloak.env"
  fi
  # shellcheck disable=SC1090
  set -a; source "$SECRETS/keycloak.env"; set +a
}

cmd_fetch() {
  if [[ -x "$KC_HOME/bin/kc.sh" ]]; then
    echo "distribucion ya presente en $KC_HOME"
    return 0
  fi
  local zip="$KC_HOME.zip"
  local url="https://repo1.maven.org/maven2/org/keycloak/keycloak-quarkus-dist/$KC_VERSION/keycloak-quarkus-dist-$KC_VERSION.zip"
  echo "descargando Keycloak $KC_VERSION desde Maven Central..."
  curl -sSfL -o "$zip" "$url"
  mkdir -p "$(dirname "$KC_HOME")"
  unzip -q -o "$zip" -d "$(dirname "$KC_HOME")"
  [[ -x "$KC_HOME/bin/kc.sh" ]] || { echo "la descarga no contiene bin/kc.sh" >&2; exit 1; }
  echo "Keycloak $KC_VERSION listo en $KC_HOME"
}

is_up() { curl -sf -o /dev/null "$KC_URL/realms/master"; }

cmd_start() {
  ensure_secrets
  cmd_fetch
  if is_up; then echo "Keycloak ya responde en $KC_URL"; return 0; fi
  nohup env KC_BOOTSTRAP_ADMIN_USERNAME="$KC_BOOTSTRAP_ADMIN_USERNAME" \
            KC_BOOTSTRAP_ADMIN_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" \
    "$KC_HOME/bin/kc.sh" start-dev --http-port="$KC_PORT" --http-host="$KC_HOST" \
    > "$KC_HOME/kc.log" 2>&1 &
  for _ in $(seq 1 90); do
    is_up && { echo "Keycloak arrancado en $KC_URL"; return 0; }
    sleep 2
  done
  echo "Keycloak no respondio; ultimas lineas del log:" >&2
  tail -20 "$KC_HOME/kc.log" >&2
  exit 1
}

cmd_stop() {
  pkill -f "kc.sh start-dev --http-port=$KC_PORT" 2>/dev/null || true
  pkill -f "keycloak-$KC_VERSION.*quarkus-run.jar" 2>/dev/null || true
  echo "Keycloak detenido (los datos del realm se conservan)"
}

kcadm() { "$KC_HOME/bin/kcadm.sh" "$@" --server "$KC_URL" --realm master --no-config 2>/dev/null; }

kcadm_auth() {
  "$KC_HOME/bin/kcadm.sh" config credentials --server "$KC_URL" --realm master \
    --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" >/dev/null
}

cmd_provision() {
  ensure_secrets
  is_up || { echo "Keycloak no responde; ejecuta '$0 start' primero" >&2; exit 1; }
  kcadm_auth

  if "$KC_HOME/bin/kcadm.sh" get "realms/$REALM" >/dev/null 2>&1; then
    echo "realm '$REALM' ya existe; se actualiza la configuracion del cliente"
  else
    "$KC_HOME/bin/kcadm.sh" create realms -f "$ROOT/infra/keycloak/realm-jornada.json" >/dev/null
    echo "realm '$REALM' importado"
  fi

  local cid
  cid=$("$KC_HOME/bin/kcadm.sh" get clients -r "$REALM" -q "clientId=$CLIENT" --fields id --format csv --noquotes | head -1)
  [[ -n "$cid" ]] || { echo "no se encontro el cliente $CLIENT en el realm" >&2; exit 1; }

  # El secreto se regenera y SOLO se guarda en el fichero local ignorado por Git:
  # nunca viaja en el realm versionado.
  "$KC_HOME/bin/kcadm.sh" create "clients/$cid/client-secret" -r "$REALM" >/dev/null
  local secret
  secret=$("$KC_HOME/bin/kcadm.sh" get "clients/$cid/client-secret" -r "$REALM" --fields value --format csv --noquotes | head -1)
  [[ -n "$secret" ]] || { echo "no se pudo leer el secreto del cliente" >&2; exit 1; }

  grep -v '^JORNADA_OIDC_' "$SECRETS/keycloak.env" > "$SECRETS/keycloak.env.tmp"
  cat >> "$SECRETS/keycloak.env.tmp" <<EOF
JORNADA_OIDC_AUTH_SERVER_URL=$KC_URL/realms/$REALM
JORNADA_OIDC_CLIENT_ID=$CLIENT
JORNADA_OIDC_CLIENT_SECRET=$secret
EOF
  mv "$SECRETS/keycloak.env.tmp" "$SECRETS/keycloak.env"
  chmod 600 "$SECRETS/keycloak.env"
  echo "cliente '$CLIENT' configurado; credenciales en infra/secrets/keycloak.env"
}

cmd_status() {
  if is_up; then
    echo "Keycloak: ARRIBA en $KC_URL"
    curl -sf "$KC_URL/realms/$REALM/.well-known/openid-configuration" >/dev/null 2>&1 \
      && echo "realm '$REALM': disponible" \
      || echo "realm '$REALM': NO disponible (ejecuta '$0 provision')"
  else
    echo "Keycloak: ABAJO"
  fi
}

case "${1:-}" in
  fetch)     cmd_fetch ;;
  start)     cmd_start ;;
  stop)      cmd_stop ;;
  provision) cmd_provision ;;
  status)    cmd_status ;;
  up)        cmd_start; cmd_provision; cmd_status ;;
  *) cat <<USO
uso: $0 <comando>
  fetch       descarga la distribucion oficial desde Maven Central
  start       arranca Keycloak en $KC_URL (genera secretos si faltan)
  provision   importa el realm '$REALM' y rota el secreto del cliente
  up          start + provision + status
  status      comprueba si responde y si el realm esta disponible
  stop        detiene Keycloak conservando los datos
USO
     exit 1 ;;
esac
