#!/usr/bin/env bash
# Ejecuta las pruebas del backend dentro de un contenedor con el JDK 25, para que el resultado sea el mismo
# en la máquina virtual de Vagrant, en cualquier Linux con Docker y en el CI. No hace falta instalar Java.
#
# Uso, desde la carpeta backend/ (dentro de la máquina virtual o en cualquier equipo con Docker):
#   scripts/run-tests.sh            todas las pruebas: unitarias e integración (./mvnw verify)
#   scripts/run-tests.sh unit       solo las unitarias (./mvnw test)
#   scripts/run-tests.sh <args>     otros argumentos para Maven, por ejemplo: -Dtest=TaxBreakdownTest test
#
# Desde Windows, sin entrar a la máquina virtual:
#   vagrant ssh -c "cd /vagrant/backend && scripts/run-tests.sh unit"
#
# Las pruebas de integración usan Testcontainers: el contenedor recibe el socket de Docker de la máquina
# para crear sus bases PostgreSQL temporales al lado. Las dependencias de Maven se guardan en el volumen
# "pos-maven-cache", así que solo la primera corrida las descarga. Con MAVEN_CACHE=<carpeta> se usa esa carpeta en su
# lugar (el CI la guarda entre corridas para no descargar todo cada vez).
set -euo pipefail

cd "$(dirname "$0")/.."

case "${1:-all}" in
  all)  maven_args=(-B verify) ;;
  unit) maven_args=(-B test) ;;
  *)    maven_args=(-B "$@") ;;
esac

docker run --rm \
  -v "$PWD":/workspace \
  -v "${MAVEN_CACHE:-pos-maven-cache}":/root/.m2 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  --add-host host.docker.internal:host-gateway \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /workspace \
  eclipse-temurin:25-jdk \
  bash -c 'status=0; ./mvnw "$@" || status=$?; chown -R '"$(id -u):$(id -g)"' target 2>/dev/null || true; exit $status' \
  run-tests "${maven_args[@]}"

# Con la corrida completa, muestra la cobertura combinada de los paquetes domain (reporte en target/site/jacoco).
if [[ "${1:-all}" == all && -f target/site/jacoco/jacoco.csv ]]; then
  scripts/coverage-summary.sh
fi
