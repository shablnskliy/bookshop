#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
pids=()
stop() {
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
}
trap stop EXIT
trap 'exit 0' INT TERM
for service in inventory payments notifications orders; do
  java -Xmx128m -jar "$service/target/$service-1.0.jar" &
  pids+=("$!")
done
wait
