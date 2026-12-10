#!/usr/bin/env bash
# Jornada Local · ciclo de vida de la base de datos local (dev/test).
# Idempotente. Nunca actua sobre una base de datos que no sea dev/test/demo.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SECRETS="$ROOT/infra/secrets"
PGBIN="${PGBIN:-/usr/lib/postgresql/16/bin}"
PGHOST="${PGHOST:-127.0.0.1}"
PGPORT="${PGPORT:-5432}"
SUPERUSER="${PGSUPERUSER:-postgres}"

# Las bases permitidas por nombre: guarda contra tocar datos reales (spec §2).
ALLOWED_DBS="jornada_dev jornada_test jornada_demo jornada_e2e"

su_psql() { su -s /bin/bash "$SUPERUSER" -c "psql -v ON_ERROR_STOP=1 $*"; }

gen_secret() { head -c 32 /dev/urandom | base64 | tr -d '/+=' | head -c 32; }

ensure_secrets() {
  mkdir -p "$SECRETS"; chmod 700 "$SECRETS"
  if [[ ! -f "$SECRETS/db.env" ]]; then
    cat > "$SECRETS/db.env" <<EOF
# Generado localmente $(date -Iseconds). Ignorado por Git. No versionar.
JORNADA_DB_OWNER_PASSWORD=$(gen_secret)
JORNADA_DB_APP_PASSWORD=$(gen_secret)
EOF
    chmod 600 "$SECRETS/db.env"
    echo "secretos generados en infra/secrets/db.env"
  fi
  # shellcheck disable=SC1090
  set -a; source "$SECRETS/db.env"; set +a
}

guard_db() {
  local db="$1"
  for ok in $ALLOWED_DBS; do [[ "$db" == "$ok" ]] && return 0; done
  echo "RECHAZADO: '$db' no esta en la lista permitida ($ALLOWED_DBS)" >&2
  exit 2
}

cmd_provision() {
  ensure_secrets
  su_psql -tAc "\"select 1 from pg_roles where rolname='jornada_owner'\"" | grep -q 1 \
    || su_psql -c "\"create role jornada_owner login password '$JORNADA_DB_OWNER_PASSWORD' noinherit\""
  su_psql -tAc "\"select 1 from pg_roles where rolname='jornada_app'\"" | grep -q 1 \
    || su_psql -c "\"create role jornada_app login password '$JORNADA_DB_APP_PASSWORD' noinherit nosuperuser nocreatedb nocreaterole nobypassrls\""
  # Rotacion de contrasena idempotente y refuerzo de atributos minimos.
  su_psql -c "\"alter role jornada_owner password '$JORNADA_DB_OWNER_PASSWORD' nosuperuser nobypassrls\""
  su_psql -c "\"alter role jornada_app   password '$JORNADA_DB_APP_PASSWORD'   nosuperuser nobypassrls nocreatedb nocreaterole\""
  echo "roles jornada_owner / jornada_app aprovisionados"
}

cmd_create() {
  local db="${1:-jornada_dev}"; guard_db "$db"; ensure_secrets
  su_psql -tAc "\"select 1 from pg_database where datname='$db'\"" | grep -q 1 \
    || su_psql -c "\"create database $db owner jornada_owner encoding 'UTF8'\""
  # El rol de aplicacion no puede crear objetos en el esquema publico.
  su_psql -d "$db" -c "\"revoke create on schema public from public\"" >/dev/null
  su_psql -d "$db" -c "\"grant connect on database $db to jornada_app\"" >/dev/null
  echo "base de datos $db lista"
}

cmd_drop_test() {
  local db="${1:-jornada_test}" yes="${2:-}"
  [[ " $ALLOWED_DBS " == *" $db "* ]] \
    || { echo "solo bases desechables: $ALLOWED_DBS" >&2; exit 2; }
  if [[ "$yes" != "--yes" ]]; then
    read -r -p "Se eliminara la base '$db'. Escribe el nombre para confirmar: " c
    [[ "$c" == "$db" ]] || { echo "cancelado"; exit 1; }
  fi
  su_psql -c "\"select pg_terminate_backend(pid) from pg_stat_activity where datname='$db' and pid<>pg_backend_pid()\"" >/dev/null
  su_psql -c "\"drop database if exists $db\""
  echo "$db eliminada"
}

cmd_migrate() {
  local db="${1:-jornada_dev}"; guard_db "$db"; ensure_secrets
  local cp="$ROOT/backend/target/cp.txt"
  if [[ ! -f "$cp" || ! -d "$ROOT/backend/target/classes" ]]; then
    (cd "$ROOT/backend" && ./mvnw -B -q compile dependency:build-classpath \
       -Dmdep.outputFile=target/cp.txt >/dev/null 2>&1) \
      || { echo "no se pudo compilar el backend para migrar" >&2; exit 1; }
  fi
  # Refresca las migraciones en target/classes (si no, se migraria con las antiguas).
  (cd "$ROOT/backend" && ./mvnw -B -q process-resources >/dev/null 2>&1) \
    || { echo "no se pudieron copiar las migraciones" >&2; exit 1; }
  JORNADA_DB_URL="jdbc:postgresql://$PGHOST:$PGPORT/$db" \
  JORNADA_DB_OWNER_USER=jornada_owner \
  JORNADA_DB_OWNER_PASSWORD="$JORNADA_DB_OWNER_PASSWORD" \
    java -Djava.util.logging.manager=org.jboss.logmanager.LogManager -cp "$ROOT/backend/target/classes:$(cat "$cp")" local.jornada.tools.MigrateMain 2>&1 \
    | grep -v "Picked up"
}

cmd_start() { pg_ctlcluster 16 main start 2>/dev/null || true; pg_lsclusters | tail -n +2; }
cmd_stop()  { pg_ctlcluster 16 main stop  2>/dev/null || true; pg_lsclusters | tail -n +2; }

case "${1:-}" in
  provision) cmd_provision ;;
  create)    cmd_create "${2:-jornada_dev}" ;;
  migrate)   cmd_migrate "${2:-jornada_dev}" ;;
  reset)     cmd_drop_test "${2:-jornada_test}" "${3:-}"; cmd_create "${2:-jornada_test}"; cmd_migrate "${2:-jornada_test}" ;;
  reset-test) cmd_drop_test "${2:-jornada_test}" "${3:-}"; cmd_create "${2:-jornada_test}"; cmd_migrate "${2:-jornada_test}" ;;
  start)     cmd_start ;;
  stop)      cmd_stop ;;
  *) cat <<USO
uso: $0 <comando>
  provision            crea/rota los roles jornada_owner y jornada_app
  create [db]          crea la base (solo $ALLOWED_DBS)
  migrate [db]         aplica las migraciones con Flyway y el rol propietario
  reset <db> [--yes]   recrea jornada_dev/test/demo (pide confirmacion salvo --yes)
  start | stop         arranca o para el cluster local
USO
     exit 1 ;;
esac
