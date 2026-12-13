#!/usr/bin/env bash
# Ejecuta las pruebas unitarias del frontend (Vitest) dentro de un contenedor node:22, igual en la máquina virtual de
# Vagrant y en el CI, para que el resultado se pueda reproducir.
#
# Uso, desde la raíz del repositorio:
#   scripts/run-tests.sh
# En la máquina virtual (desde Windows):
#   vagrant ssh -c "cd /pointOfSales-frontend && scripts/run-tests.sh"
#
# node_modules vive en el volumen "pos-frontend-node-modules" para no mezclarse con el de Windows en la carpeta compartida.
set -euo pipefail

cd "$(dirname "$0")/.."

docker run --rm \
  -v "$PWD":/app \
  -v pos-frontend-node-modules:/app/node_modules \
  -w /app \
  node:22 \
  bash -c 'npm ci --no-audit --no-fund && node scripts/check-i18n.mjs && npx ng test --watch=false'
