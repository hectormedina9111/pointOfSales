#!/usr/bin/env bash
# Pruebas de extremo a extremo (Playwright): levanta la central y las dos tiendas con sus webs sobre bases limpias,
# corre las pruebas de e2e/ en Chromium y al final borra todo (contenedores y bases). Igual en la máquina virtual de
# Vagrant y en el CI.
#
# Uso, desde la raíz del repositorio (el frontend debe estar clonado al lado, en ../pointOfSales-frontend):
#   scripts/run-e2e.sh                     todas las pruebas
#   scripts/run-e2e.sh tests/e2e-01-*.ts   solo algunas (argumentos de "playwright test")
# En la máquina virtual (desde Windows):
#   vagrant ssh -c "cd /vagrant && scripts/run-e2e.sh"
#
# No toca el entorno de desarrollo: usa su propio proyecto de compose ("pos-e2e"), sus propias bases y las IPs de
# loopback 127.0.0.10, .11 y .12. El reporte queda en e2e/playwright-report y, de cada fallo, la traza, el video y la
# captura en e2e/test-results.
set -euo pipefail

cd "$(dirname "$0")/.."

export COMPOSE_PROJECT_NAME=pos-e2e
export POS_CENTRAL_IP=127.0.0.10
export POS_STORE1_IP=127.0.0.11
export POS_STORE2_IP=127.0.0.12
# Valor de prueba, solo para este ambiente que se crea y se borra en cada corrida.
export POS_ADMIN_INITIAL_PASSWORD=E2e-Initial-123

frontend_i18n="$(cd .. && pwd)/pointOfSales-frontend/public/i18n"
if [[ ! -f "$frontend_i18n/es.json" ]]; then
  echo "Falta el frontend en ../pointOfSales-frontend (lo necesitan las webs y los textos de las pruebas)" >&2
  exit 1
fi

compose=(docker compose -f docker-compose.yml --profile web)
cleanup() { "${compose[@]}" down -v --remove-orphans >/dev/null 2>&1 || true; }
trap cleanup EXIT

cleanup
# El CI construye las imágenes antes, con caché, y pone POS_E2E_SKIP_BUILD=1.
if [[ "${POS_E2E_SKIP_BUILD:-}" == 1 ]]; then
  "${compose[@]}" up -d --no-build
else
  "${compose[@]}" up -d --build
fi

# Espera a que las tres APIs y las tres webs respondan.
wait_for() {
  local url=$1
  for _ in $(seq 1 120); do
    if curl -fsS -o /dev/null "$url"; then
      return 0
    fi
    sleep 2
  done
  echo "No respondió a tiempo: $url" >&2
  "${compose[@]}" logs --tail 80 >&2
  return 1
}
for ip in "$POS_CENTRAL_IP" "$POS_STORE1_IP" "$POS_STORE2_IP"; do
  wait_for "http://$ip:8080/actuator/health"
  wait_for "http://$ip/"
done

status=0
docker run --rm \
  --network host \
  -v "$PWD/e2e":/e2e \
  -v pos-e2e-node-modules:/e2e/node_modules \
  -v "$frontend_i18n":/i18n:ro \
  -e POS_E2E_I18N=/i18n/es.json \
  -e POS_ADMIN_INITIAL_PASSWORD \
  -e CI \
  -w /e2e \
  mcr.microsoft.com/playwright:v1.66.0-noble \
  bash -c 'npm ci --no-audit --no-fund >/dev/null && npx playwright test "$@"; s=$?; chown -R '"$(id -u):$(id -g)"' playwright-report test-results 2>/dev/null || true; exit $s' \
  run-e2e "$@" || status=$?

if [[ $status -ne 0 ]]; then
  echo "Fallaron pruebas E2E. Logs de los nodos:" >&2
  "${compose[@]}" logs --tail 200 central-api store1-api store2-api >&2 || true
fi
exit $status
