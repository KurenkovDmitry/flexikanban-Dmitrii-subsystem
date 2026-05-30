#!/usr/bin/env bash
set -euo pipefail

NETWORK_NAME="${1:-monitoring-net}"
DOCKER_BIN="${DOCKER_CMD:-docker}"
NETWORK_DRIVER="${NETWORK_DRIVER:-bridge}"
NETWORK_INTERNAL="${NETWORK_INTERNAL:-false}"

if ! command -v "$DOCKER_BIN" >/dev/null 2>&1; then
  echo "Unable to locate docker binary (looked for '$DOCKER_BIN')." >&2
  exit 1
fi

if "$DOCKER_BIN" network inspect "$NETWORK_NAME" >/dev/null 2>&1; then
  echo "Docker network '$NETWORK_NAME' already exists."
  exit 0
fi

echo "Creating docker network '$NETWORK_NAME' with driver '$NETWORK_DRIVER'."
CREATE_ARGS=(--driver "$NETWORK_DRIVER")
case "${NETWORK_INTERNAL,,}" in
  1|true|yes)
    CREATE_ARGS+=(--internal)
    ;;
esac
"$DOCKER_BIN" network create "${CREATE_ARGS[@]}" "$NETWORK_NAME"
echo "Network '$NETWORK_NAME' created."
