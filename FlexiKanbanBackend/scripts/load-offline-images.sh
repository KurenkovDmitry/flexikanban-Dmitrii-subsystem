#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DOCKER_BIN="${DOCKER_CMD:-docker}"
SHARED_DIR_ENV="${SHARED_DIR:-}"

if ! command -v "$DOCKER_BIN" >/dev/null 2>&1; then
  echo "Unable to locate docker binary (looked for '$DOCKER_BIN')." >&2
  exit 1
fi

# Map of docker image tags to tarball filenames
declare -A IMAGE_TARS=(
  ["bitnami/zookeeper:3.9"]="zookeeper_3.9.tar"
  ["bitnami/kafka:3.7"]="kafka_3.7.tar"
)

for image in "${!IMAGE_TARS[@]}"; do
  if "$DOCKER_BIN" image inspect "$image" >/dev/null 2>&1; then
    echo "Image $image already present locally; skipping load."
    continue
  fi

  tar_name="${IMAGE_TARS[$image]}"
  candidates=()
  candidates+=("$ROOT_DIR/$tar_name")
  candidates+=("$ROOT_DIR/../$tar_name")
  candidates+=("$ROOT_DIR/shared/$tar_name")
  candidates+=("$ROOT_DIR/shared/offline-images/$tar_name")
  if [ -n "$SHARED_DIR_ENV" ]; then
    candidates+=("$SHARED_DIR_ENV/$tar_name")
    candidates+=("$SHARED_DIR_ENV/offline-images/$tar_name")
  fi

  tar_path=""
  for candidate in "${candidates[@]}"; do
    if [ -f "$candidate" ]; then
      tar_path="$candidate"
      break
    fi
  done

  if [ -z "$tar_path" ]; then
    echo "Tarball $tar_name not found; docker will attempt to pull $image during build." >&2
    continue
  fi

  echo "Loading $image from $tar_path ..."
  "$DOCKER_BIN" load -i "$tar_path"
  echo "Loaded $image."

done
