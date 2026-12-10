#!/usr/bin/env bash
# Jornada Local · backend en local, con los secretos de infra/secrets y OIDC activo.
# Uso: backend-local.sh start|stop|status|logs|build
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SECRETS="$ROOT/infra/secrets"
RUN="$ROOT/backend/target/run"
JAR="$ROOT/backend/target/quarkus-app/quarkus-run.jar"
PORT="${JORNADA_BACKEND_PORT:-8080}"
DB="${JORNADA_DB_NAME:-jornada_dev}"

load_env() {
  for f in db.env keycloak.env app.env; do
    [[ -f "$SECRETS/$f" ]] || { echo "falta infra/secrets/$f (ejecuta db-local.sh provision / keycloak-local.sh up)" >&2; exit 1; }
    set -a; source "$SECRETS/$f"; set +a
  done
  export JORNADA_OIDC_ENABLED=true
  export JORNADA_DB_URL="jdbc:postgresql://127.0.0.1:5432/$DB"
}

port_busy() { (exec 3<>"/dev/tcp/127.0.0.1/$PORT") 2>/dev/null; }

cmd_build() { (cd "$ROOT/backend" && ./mvnw -B -q package -DskipTests 2>&1 | grep -v "Picked up"); }

cmd_start() {
  if port_busy; then echo "el puerto $PORT ya esta ocupado (otro proceso); no se toca" >&2; exit 3; fi
  [[ -f "$JAR" ]] || cmd_build
  load_env; mkdir -p "$RUN"
  nohup java -jar "$JAR" > "$RUN/backend.log" 2>&1 &
  echo $! > "$RUN/backend.pid"
  for _ in $(seq 1 60); do
    curl -sf -o /dev/null "http://127.0.0.1:$PORT/q/health/ready" && { echo "backend listo en http://127.0.0.1:$PORT (BD $DB)"; return 0; }
    sleep 2
  done
  echo "el backend no respondio; ultimas lineas:" >&2; tail -25 "$RUN/backend.log" >&2; exit 1
}

cmd_stop() {
  if [[ -f "$RUN/backend.pid" ]]; then kill "$(cat "$RUN/backend.pid")" 2>/dev/null || true; rm -f "$RUN/backend.pid"; fi
  for _ in $(seq 1 20); do port_busy || break; sleep 1; done
  echo "backend detenido"
}

cmd_status() {
  curl -sf "http://127.0.0.1:$PORT/q/health/ready" >/dev/null && echo "backend: ARRIBA en :$PORT" || echo "backend: ABAJO"
}

case "${1:-}" in
  build) cmd_build ;; start) cmd_start ;; stop) cmd_stop ;; status) cmd_status ;;
  logs) tail -n "${2:-60}" "$RUN/backend.log" ;;
  *) echo "uso: $0 build|start|stop|status|logs"; exit 1 ;;
esac
