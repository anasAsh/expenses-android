#!/usr/bin/env bash
#
# coverage-ratchet.sh
#
# Reads the line coverage percentage from the JaCoCo XML report and compares it
# against `coverage-baseline.txt` at the repo root.
#   - Prints `line%: NN.N` (the new measurement).
#   - Prints `baseline: NN.N`.
#   - Exits 0 if new >= baseline.
#   - Exits 1 if new < baseline (PR check fails).
#
# Usage: scripts/coverage-ratchet.sh [path-to-jacoco-xml] [path-to-baseline]
#   defaults: app/build/reports/jacoco/jacocoTestReport/jacocoTestReport.xml
#             coverage-baseline.txt
#
# Promote the baseline on the merge commit:
#   echo "12.3" > coverage-baseline.txt
#   git commit -am "ci: bump coverage baseline to 12.3"

set -euo pipefail

REPORT="${1:-app/build/reports/jacoco/jacocoTestReport/jacocoTestReport.xml}"
BASELINE_FILE="${2:-coverage-baseline.txt}"

if [[ ! -f "$REPORT" ]]; then
  echo "coverage-ratchet: report not found at $REPORT" >&2
  echo "Run: ./gradlew :app:jacocoTestReport" >&2
  exit 2
fi

# JaCoCo XML report ends with a root <counter type="LINE" missed="X" covered="Y"/>
# element that sums every class. Parse it with awk — no XML parser needed.
read -r MISSED COVERED < <(
  awk -v RS='<counter' '
    /type="LINE"/ {
      missed=""; covered=""
      n=split($0, parts, /[ "]+/)
      for (i=1; i<=n; i++) {
        if (parts[i] == "missed=")  missed=parts[i+1]
        if (parts[i] == "covered=") covered=parts[i+1]
      }
      m=missed; c=covered
    }
    END { print m, c }
  ' "$REPORT"
)

if [[ -z "${MISSED:-}" || -z "${COVERED:-}" ]]; then
  echo "coverage-ratchet: could not parse LINE counter from $REPORT" >&2
  exit 2
fi

TOTAL=$(( MISSED + COVERED ))
if [[ "$TOTAL" -eq 0 ]]; then
  echo "coverage-ratchet: zero lines counted — JaCoCo exclusions too aggressive?" >&2
  exit 2
fi

# Print as one decimal: covered/total*100, rounded down (use awk for portability).
PERCENT=$(awk -v c="$COVERED" -v t="$TOTAL" 'BEGIN { printf "%.1f", (c/t)*100 }')

BASELINE="0.0"
if [[ -f "$BASELINE_FILE" ]]; then
  BASELINE=$(tr -d ' \t\r\n' < "$BASELINE_FILE")
fi

echo "line%:    $PERCENT"
echo "baseline: $BASELINE"

# bc may not be present on stripped CI images — use awk.
PASS=$(awk -v p="$PERCENT" -v b="$BASELINE" 'BEGIN { print (p+0 >= b+0) ? "1" : "0" }')

if [[ "$PASS" != "1" ]]; then
  echo "coverage-ratchet: REGRESSION — $PERCENT% is below the $BASELINE% baseline." >&2
  echo "Add tests to lift it back up, or (if intentional) lower coverage-baseline.txt." >&2
  exit 1
fi

echo "coverage-ratchet: OK (≥ baseline)"
