#!/usr/bin/env bash
# Builds the library, the samples and the Telegram mock, starts the Docker e2e environment,
# runs every scenario in e2e/tests/run_e2e.py and tears the environment down.
#
# Usage: e2e/run.sh [--no-build] [--keep] [-- <run_e2e.py args, e.g. --only kafka,rabbit>]
#   --no-build  reuse the jars already in */target (images are still rebuilt from them)
#   --keep      leave the containers running afterwards (inspect with: docker compose -p easygram-e2e ps)
# Env: MVN (default: mvn), E2E_PROJECT (compose project name, default: easygram-e2e)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MVN="${MVN:-mvn}"
export E2E_PROJECT="${E2E_PROJECT:-easygram-e2e}"
COMPOSE=(docker compose -p "$E2E_PROJECT" -f "$ROOT/e2e/docker-compose.yml")
LOG_DIR="$ROOT/e2e/target/logs"

build=1 keep=0 runner_args=()
while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-build) build=0 ;;
    --keep) keep=1 ;;
    --) shift; runner_args=("$@"); break ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
  shift
done

step() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }

if [[ $build == 1 ]]; then
  step "Installing the library into the local Maven repository"
  "$MVN" -B -q -f "$ROOT/pom.xml" install -DskipTests -Dmaven.javadoc.skip=true
  step "Packaging the samples"
  "$MVN" -B -q -f "$ROOT/samples/pom.xml" package -DskipTests
  "$MVN" -B -q -f "$ROOT/samples/producer-bot/pom.xml" package -DskipTests
  step "Packaging the Telegram mock"
  "$MVN" -B -q -f "$ROOT/e2e/telegram-mock-server/pom.xml" package -DskipTests
fi

save_logs() {
  step "$1 — saving container logs to $LOG_DIR"
  rm -rf "$LOG_DIR" && mkdir -p "$LOG_DIR"
  for svc in $("${COMPOSE[@]}" config --services); do
    "${COMPOSE[@]}" logs --no-color "$svc" > "$LOG_DIR/$svc.log" 2>&1 || true
  done
}

finish() {
  if [[ $keep == 0 ]]; then
    step "Stopping the environment"
    "${COMPOSE[@]}" down -v --remove-orphans >/dev/null
  fi
  exit "$1"
}

step "Starting the environment (fresh state)"
"${COMPOSE[@]}" down -v --remove-orphans >/dev/null 2>&1 || true
if ! "${COMPOSE[@]}" up -d --build --wait --wait-timeout 300; then
  "${COMPOSE[@]}" ps -a
  save_logs "Environment did not become healthy"
  finish 1
fi

step "Running the scenarios"
set +e
python3 "$ROOT/e2e/tests/run_e2e.py" ${runner_args[@]+"${runner_args[@]}"}
rc=$?
set -e
[[ $rc == 0 ]] || save_logs "Scenarios failed"
finish $rc
