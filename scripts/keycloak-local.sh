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
    "$KC_HOME/bin/kc.sh" start-dev --http-port="$KC_PORT" --http-host="$KC_HOST" ${KC_EXTRA_ARGS:-} \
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
    # Reaplica los ajustes del realm (politicas, caducidades, OTP) sin tocar usuarios.
    "$KC_HOME/bin/kcadm.sh" update "realms/$REALM" -f "$ROOT/infra/keycloak/realm-jornada.json" >/dev/null
    echo "realm '$REALM' ya existe; ajustes reaplicados"
  else
    "$KC_HOME/bin/kcadm.sh" create realms -f "$ROOT/infra/keycloak/realm-jornada.json" >/dev/null
    echo "realm '$REALM' importado"
  fi

  local cid
  cid=$("$KC_HOME/bin/kcadm.sh" get clients -r "$REALM" -q "clientId=$CLIENT" --fields id --format csv --noquotes | head -1)
  [[ -n "$cid" ]] || { echo "no se encontro el cliente $CLIENT en el realm" >&2; exit 1; }

  # El secreto se genera UNA vez y se mantiene: rotarlo en cada ejecucion dejaria
  # obsoleto el de un backend ya arrancado. Solo vive en el fichero local ignorado
  # por Git; nunca viaja en el realm versionado.
  local secret
  secret=$(grep '^JORNADA_OIDC_CLIENT_SECRET=' "$SECRETS/keycloak.env" 2>/dev/null | cut -d= -f2- || true)
  [[ -n "$secret" ]] || secret=$(gen_secret)
  "$KC_HOME/bin/kcadm.sh" update "clients/$cid" -r "$REALM" -s "secret=$secret" >/dev/null

  # Cliente de administracion: cuenta de servicio con permisos MINIMOS para crear y
  # restablecer usuarios (no es el administrador de Keycloak). Lo usa el backend para
  # dar de alta cuentas de trabajadores.
  local admin_cid="jornada-admin" admin_secret admin_uuid
  admin_secret=$(grep '^JORNADA_KC_ADMIN_CLIENT_SECRET=' "$SECRETS/keycloak.env" 2>/dev/null | cut -d= -f2- || true)
  [[ -n "$admin_secret" ]] || admin_secret=$(gen_secret)
  admin_uuid=$("$KC_HOME/bin/kcadm.sh" get clients -r "$REALM" -q "clientId=$admin_cid" --fields id --format csv --noquotes | head -1)
  if [[ -z "$admin_uuid" ]]; then
    "$KC_HOME/bin/kcadm.sh" create clients -r "$REALM" -s "clientId=$admin_cid" -s enabled=true \
      -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false \
      -s directAccessGrantsEnabled=false -s protocol=openid-connect >/dev/null
    admin_uuid=$("$KC_HOME/bin/kcadm.sh" get clients -r "$REALM" -q "clientId=$admin_cid" --fields id --format csv --noquotes | head -1)
  fi
  "$KC_HOME/bin/kcadm.sh" update "clients/$admin_uuid" -r "$REALM" -s "secret=$admin_secret" \
    -s 'attributes."client_credentials.use_refresh_token"=false' >/dev/null
  # Keycloak >= 26 exige el scope «kc-admin-api» para aceptar un token en la API de
  # administracion: sin el, un token con todos los roles recibe 401 «missing the required
  # admin API scope». El scope trae el audience; los roles de realm-management siguen
  # limitando lo que la cuenta puede hacer (usuarios si, clientes no).
  local scope_id
  scope_id=$("$KC_HOME/bin/kcadm.sh" get client-scopes -r "$REALM" --fields id,name --format csv --noquotes | grep ',kc-admin-api' | cut -d, -f1)
  [[ -n "$scope_id" ]] && "$KC_HOME/bin/kcadm.sh" update "clients/$admin_uuid/default-client-scopes/$scope_id" -r "$REALM" >/dev/null
  "$KC_HOME/bin/kcadm.sh" add-roles -r "$REALM" --uusername "service-account-$admin_cid" \
    --cclientid realm-management --rolename manage-users --rolename query-users --rolename view-users >/dev/null 2>&1 || true

  # AMR: el token debe PROBAR que se uso el segundo factor en esta sesion.
  # 1) mapper amr en el cliente; 2) el autenticador OTP del flujo declara "otp".
  if ! "$KC_HOME/bin/kcadm.sh" get "clients/$cid/protocol-mappers/models" -r "$REALM" 2>/dev/null | grep -q 'oidc-amr-mapper'; then
    "$KC_HOME/bin/kcadm.sh" create "clients/$cid/protocol-mappers/models" -r "$REALM" \
      -s name=amr -s protocol=openid-connect -s protocolMapper=oidc-amr-mapper \
      -s 'config."id.token.claim"=true' -s 'config."access.token.claim"=true' >/dev/null
  fi
  local execs ex_id
  execs=$("$KC_HOME/bin/kcadm.sh" get authentication/flows/browser/executions -r "$REALM" 2>/dev/null)
  for spec in "auth-otp-form:otp" "auth-username-password-form:pwd"; do
    local provider="${spec%%:*}" amr="${spec##*:}"
    ex_id=$(printf '%s' "$execs" | python3 -c "
import json,sys
for e in json.load(sys.stdin):
    if e.get('providerId')=='$provider' and not e.get('authenticationConfig'):
        print(e['id']); break")
    if [[ -n "$ex_id" ]]; then
      "$KC_HOME/bin/kcadm.sh" create "authentication/executions/$ex_id/config" -r "$REALM" \
        -s "alias=amr-$amr" -s "config.\"default.reference.value\"=$amr" \
        -s 'config."default.reference.maxAge"=36000' >/dev/null
    fi
  done

  grep -v -e '^JORNADA_OIDC_' -e '^JORNADA_KC_ADMIN_' "$SECRETS/keycloak.env" > "$SECRETS/keycloak.env.tmp"
  cat >> "$SECRETS/keycloak.env.tmp" <<EOF
JORNADA_OIDC_AUTH_SERVER_URL=$KC_URL/realms/$REALM
JORNADA_OIDC_CLIENT_ID=$CLIENT
JORNADA_OIDC_CLIENT_SECRET=$secret
JORNADA_KC_ADMIN_URL=$KC_URL
JORNADA_KC_ADMIN_REALM=$REALM
JORNADA_KC_ADMIN_CLIENT_ID=$admin_cid
JORNADA_KC_ADMIN_CLIENT_SECRET=$admin_secret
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
