#!/usr/bin/env bash
# Resume la cobertura combinada (unitarias + integración) de los paquetes domain, por módulo, a partir del CSV de
# JaCoCo que deja "scripts/run-tests.sh" (fase verify) en target/site/jacoco/jacoco.csv. La meta del plan es 80 % de
# líneas en domain.
#
# Uso: scripts/coverage-summary.sh [ruta-al-csv]
set -euo pipefail

csv="${1:-target/site/jacoco/jacoco.csv}"
if [[ ! -f "$csv" ]]; then
  echo "No hay reporte de cobertura en $csv (se genera con: scripts/run-tests.sh)" >&2
  exit 1
fi

# Columnas: GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,
#           LINE_MISSED,LINE_COVERED,COMPLEXITY_MISSED,COMPLEXITY_COVERED,METHOD_MISSED,METHOD_COVERED
# awk sin extensiones de gawk (en Ubuntu viene mawk): las filas se ordenan con sort y el total va aparte.
summary=$(awk -F, '
  NR == 1 { next }
  {
    split($2, parts, ".")
    module = (parts[4] == "" ? "(raiz)" : parts[4])
    layer = parts[5]
    all_missed[module] += $8; all_covered[module] += $9
    if (layer == "domain") {
      dom_missed[module] += $8; dom_covered[module] += $9
      dom_bmissed[module] += $6; dom_bcovered[module] += $7
      total_missed += $8; total_covered += $9
    }
    modules[module] = 1
  }
  function pct(c, m) { return (c + m) == 0 ? 0 : 100 * c / (c + m) }
  END {
    for (m in modules) {
      d = (dom_covered[m] + dom_missed[m]) == 0 ? "-" : sprintf("%.1f %% (%d/%d)", pct(dom_covered[m], dom_missed[m]), dom_covered[m], dom_covered[m] + dom_missed[m])
      b = (dom_bcovered[m] + dom_bmissed[m]) == 0 ? "-" : sprintf("%.1f %%", pct(dom_bcovered[m], dom_bmissed[m]))
      printf "ROW %-14s %22s %14s %14.1f %%\n", m, d, b, pct(all_covered[m], all_missed[m])
    }
    printf "TOTAL %.1f %d %d\n", pct(total_covered, total_missed), total_covered, total_covered + total_missed
  }' "$csv")

echo
echo "Cobertura de lineas (unitarias + integracion)"
printf "%-14s %22s %14s %16s\n" "Modulo" "domain (lineas)" "domain ramas" "modulo completo"
grep '^ROW ' <<<"$summary" | sed 's/^ROW //' | sort
read -r _ total covered lines < <(grep '^TOTAL ' <<<"$summary")
echo
echo "Total domain: ${total} % de lineas (${covered} de ${lines}). Meta del plan: 80 %."
