#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<USAGE
Usage:
  scripts/server-prep.sh --host user@server [options]

Required:
  --host <user@server>        SSH target

Options:
  --domain <domain>           server_name for nginx (default: _)
  --app-root <path>           app root on server (default: /home/flexikanban/flexikanban-backend)
  --env-file <local-path>     local .env to upload into shared/.env
  --kafka-tar <local-path>    optional kafka_3.7.tar to upload into shared/offline-images
  --zookeeper-tar <local-path> optional zookeeper_3.9.tar to upload into shared/offline-images
  --ssh-port <port>           SSH port (default: 22)
  --ssh-key <key-path>        private SSH key
  --enable-ufw                enable UFW and open SSH + Nginx Full
  --help                      show this help

Examples:
  scripts/server-prep.sh --host deploy@1.2.3.4 --domain api.example.com
  scripts/server-prep.sh --host root@1.2.3.4 --env-file .env --enable-ufw
  scripts/server-prep.sh --host root@1.2.3.4 --kafka-tar ./kafka_3.7.tar --zookeeper-tar ./zookeeper_3.9.tar
USAGE
}

HOST=""
DOMAIN="_"
APP_ROOT="/home/flexikanban/flexikanban-backend"
ENV_FILE=""
KAFKA_TAR=""
ZOOKEEPER_TAR=""
SSH_PORT="22"
SSH_KEY=""
ENABLE_UFW="0"
NGINX_TEMPLATE_PATH="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/deploy/nginx/flexikanban.conf"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --host)
      HOST="${2:-}"
      shift 2
      ;;
    --domain)
      DOMAIN="${2:-}"
      shift 2
      ;;
    --app-root)
      APP_ROOT="${2:-}"
      shift 2
      ;;
    --env-file)
      ENV_FILE="${2:-}"
      shift 2
      ;;
    --kafka-tar)
      KAFKA_TAR="${2:-}"
      shift 2
      ;;
    --zookeeper-tar)
      ZOOKEEPER_TAR="${2:-}"
      shift 2
      ;;
    --ssh-port)
      SSH_PORT="${2:-}"
      shift 2
      ;;
    --ssh-key)
      SSH_KEY="${2:-}"
      shift 2
      ;;
    --enable-ufw)
      ENABLE_UFW="1"
      shift
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage
      exit 1
      ;;
  esac
done

if [[ -z "$HOST" ]]; then
  echo "--host is required" >&2
  usage
  exit 1
fi

if [[ -n "$ENV_FILE" && ! -f "$ENV_FILE" ]]; then
  echo "env file not found: $ENV_FILE" >&2
  exit 1
fi
if [[ -n "$KAFKA_TAR" && ! -f "$KAFKA_TAR" ]]; then
  echo "kafka tar not found: $KAFKA_TAR" >&2
  exit 1
fi
if [[ -n "$ZOOKEEPER_TAR" && ! -f "$ZOOKEEPER_TAR" ]]; then
  echo "zookeeper tar not found: $ZOOKEEPER_TAR" >&2
  exit 1
fi
if [[ ! -f "$NGINX_TEMPLATE_PATH" ]]; then
  echo "nginx template not found: $NGINX_TEMPLATE_PATH" >&2
  exit 1
fi

SSH_OPTS=(
  -p "$SSH_PORT"
  -o StrictHostKeyChecking=accept-new
)
if [[ -n "$SSH_KEY" ]]; then
  SSH_OPTS+=( -i "$SSH_KEY" )
fi

REMOTE_ENV_TMP=""
REMOTE_KAFKA_TMP=""
REMOTE_ZOOKEEPER_TMP=""
REMOTE_NGINX_TMP="/tmp/flexikanban-nginx-conf-$$"
if [[ -n "$ENV_FILE" ]]; then
  REMOTE_ENV_TMP="/tmp/flexikanban-shared-env-$$"
  echo "Uploading $ENV_FILE -> $HOST:$REMOTE_ENV_TMP"
  if ! scp "${SSH_OPTS[@]}" "$ENV_FILE" "$HOST:$REMOTE_ENV_TMP"; then
    echo "scp upload failed, trying fallback via ssh+cat..."
    ssh "${SSH_OPTS[@]}" "$HOST" "cat > '$REMOTE_ENV_TMP'" < "$ENV_FILE"
  fi
  ssh "${SSH_OPTS[@]}" "$HOST" "test -s '$REMOTE_ENV_TMP'"
fi
if [[ -n "$KAFKA_TAR" ]]; then
  REMOTE_KAFKA_TMP="/tmp/flexikanban-kafka_3.7-$$.tar"
  echo "Uploading $KAFKA_TAR -> $HOST:$REMOTE_KAFKA_TMP"
  if ! scp "${SSH_OPTS[@]}" "$KAFKA_TAR" "$HOST:$REMOTE_KAFKA_TMP"; then
    echo "scp upload failed, trying fallback via ssh+cat..."
    ssh "${SSH_OPTS[@]}" "$HOST" "cat > '$REMOTE_KAFKA_TMP'" < "$KAFKA_TAR"
  fi
  ssh "${SSH_OPTS[@]}" "$HOST" "test -s '$REMOTE_KAFKA_TMP'"
fi
if [[ -n "$ZOOKEEPER_TAR" ]]; then
  REMOTE_ZOOKEEPER_TMP="/tmp/flexikanban-zookeeper_3.9-$$.tar"
  echo "Uploading $ZOOKEEPER_TAR -> $HOST:$REMOTE_ZOOKEEPER_TMP"
  if ! scp "${SSH_OPTS[@]}" "$ZOOKEEPER_TAR" "$HOST:$REMOTE_ZOOKEEPER_TMP"; then
    echo "scp upload failed, trying fallback via ssh+cat..."
    ssh "${SSH_OPTS[@]}" "$HOST" "cat > '$REMOTE_ZOOKEEPER_TMP'" < "$ZOOKEEPER_TAR"
  fi
  ssh "${SSH_OPTS[@]}" "$HOST" "test -s '$REMOTE_ZOOKEEPER_TMP'"
fi

echo "Uploading $NGINX_TEMPLATE_PATH -> $HOST:$REMOTE_NGINX_TMP"
if ! scp "${SSH_OPTS[@]}" "$NGINX_TEMPLATE_PATH" "$HOST:$REMOTE_NGINX_TMP"; then
  echo "scp upload failed, trying fallback via ssh+cat..."
  ssh "${SSH_OPTS[@]}" "$HOST" "cat > '$REMOTE_NGINX_TMP'" < "$NGINX_TEMPLATE_PATH"
fi
ssh "${SSH_OPTS[@]}" "$HOST" "test -s '$REMOTE_NGINX_TMP'"

echo "Running remote server preparation on $HOST"
ssh "${SSH_OPTS[@]}" "$HOST" "bash -s" -- "$APP_ROOT" "$DOMAIN" "$REMOTE_ENV_TMP" "$ENABLE_UFW" "$REMOTE_KAFKA_TMP" "$REMOTE_ZOOKEEPER_TMP" "$REMOTE_NGINX_TMP" <<'REMOTE_SCRIPT'
set -euo pipefail

APP_ROOT="$1"
DOMAIN="$2"
REMOTE_ENV_TMP="$3"
ENABLE_UFW="$4"
REMOTE_KAFKA_TMP="$5"
REMOTE_ZOOKEEPER_TMP="$6"
REMOTE_NGINX_TMP="$7"

if command -v sudo >/dev/null 2>&1; then
  SUDO="sudo"
else
  SUDO=""
fi

if [[ "$(id -u)" -ne 0 && -z "$SUDO" ]]; then
  echo "This script needs root privileges (run as root or install sudo)." >&2
  exit 1
fi

if ! command -v apt-get >/dev/null 2>&1; then
  echo "Unsupported OS: apt-get not found. This script currently supports Debian/Ubuntu." >&2
  exit 1
fi

export DEBIAN_FRONTEND=noninteractive

$SUDO apt-get update -y
$SUDO apt-get install -y ca-certificates curl gnupg lsb-release nginx ufw openssl

install_docker_repo() {
  $SUDO install -m 0755 -d /etc/apt/keyrings
  if [[ ! -f /etc/apt/keyrings/docker.gpg ]]; then
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg | $SUDO gpg --dearmor -o /etc/apt/keyrings/docker.gpg
    $SUDO chmod a+r /etc/apt/keyrings/docker.gpg
  fi

  . /etc/os-release
  DISTRO_ID="${ID:-}"
  if [[ "$DISTRO_ID" != "ubuntu" && "$DISTRO_ID" != "debian" ]]; then
    echo "Unsupported distro for Docker apt repo: $DISTRO_ID" >&2
    exit 1
  fi
  ARCH="$(dpkg --print-architecture)"
  CODENAME="${VERSION_CODENAME:-}"
  if [[ -z "$CODENAME" ]]; then
    echo "Cannot detect VERSION_CODENAME from /etc/os-release" >&2
    exit 1
  fi

  echo "deb [arch=${ARCH} signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/${DISTRO_ID} ${CODENAME} stable" |
    $SUDO tee /etc/apt/sources.list.d/docker.list >/dev/null
}

if ! command -v docker >/dev/null 2>&1; then
  install_docker_repo
  $SUDO apt-get update -y
  $SUDO apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
else
  if ! docker compose version >/dev/null 2>&1; then
    $SUDO apt-get install -y docker-compose-plugin
  fi
fi

$SUDO systemctl enable docker
$SUDO systemctl restart docker

RUN_USER="${SUDO_USER:-$USER}"
if id -nG "$RUN_USER" | grep -qw docker; then
  echo "User $RUN_USER already in docker group"
else
  $SUDO usermod -aG docker "$RUN_USER"
  echo "User $RUN_USER added to docker group (new login required)"
fi

$SUDO mkdir -p "$APP_ROOT"/releases "$APP_ROOT"/shared "$APP_ROOT"/shared/db_backups "$APP_ROOT"/shared/offline-images "$APP_ROOT"/logs
$SUDO chown -R "$RUN_USER":"$RUN_USER" "$APP_ROOT"

ENV_TARGET="$APP_ROOT/shared/.env"
if [[ -n "$REMOTE_ENV_TMP" && -f "$REMOTE_ENV_TMP" ]]; then
  $SUDO mv "$REMOTE_ENV_TMP" "$ENV_TARGET"
  $SUDO chown "$RUN_USER":"$RUN_USER" "$ENV_TARGET"
  echo "Using uploaded .env file"
elif [[ ! -f "$ENV_TARGET" ]]; then
  rand_hex() { openssl rand -hex 32; }
  cat > /tmp/flexikanban.env <<ENVFILE
# Generated template. Replace placeholders before first deploy.

EMAIL_USERNAME=
EMAIL_PASSWORD=
EMAIL_ACCOUNTS=""

DOCKER_LOG_DRIVER=json-file
DOCKER_LOG_MAX_SIZE=10m
DOCKER_LOG_MAX_FILE=3

DB_SERVICE_DB_USER=postgres
DB_SERVICE_DB_PASSWORD=$(rand_hex)
DB_SERVICE_DB_NAME=flexikanban
DB_SERVICE_USER_DB_NAME=flexikanban_users
DB_SERVICE_PROJECT_DB_NAME=flexikanban_projects
DB_SERVICE_NOTIFICATION_DB_NAME=flexikanban_notifications
DB_SERVICE_MODERATION_DB_NAME=flexikanban_moderation
USER_SERVICE_DB_HOST=user-service-db
USER_SERVICE_DB_PORT=5432
USER_SERVICE_DB_HOST_PORT=5451
USER_SERVICE_DB_NAME=flexikanban_users
USER_SERVICE_DB_USER=postgres
USER_SERVICE_DB_PASSWORD=$(rand_hex)
PROJECT_SERVICE_DB_HOST=project-service-db
PROJECT_SERVICE_DB_PORT=5432
PROJECT_SERVICE_DB_HOST_PORT=5452
PROJECT_SERVICE_DB_NAME=flexikanban_projects
PROJECT_SERVICE_DB_USER=postgres
PROJECT_SERVICE_DB_PASSWORD=$(rand_hex)
NOTIFICATION_SERVICE_DB_HOST=notification-service-db
NOTIFICATION_SERVICE_DB_PORT=5432
NOTIFICATION_SERVICE_DB_HOST_PORT=5453
NOTIFICATION_SERVICE_DB_NAME=flexikanban_notifications
NOTIFICATION_SERVICE_DB_USER=postgres
NOTIFICATION_SERVICE_DB_PASSWORD=$(rand_hex)
MODERATION_MONGO_HOST=moderation-service-db
MODERATION_MONGO_PORT=27017
MODERATION_MONGO_DATABASE=moderation
MODERATION_MONGO_USER=moderation
MODERATION_MONGO_PASSWORD=$(rand_hex)
MODERATION_MONGO_AUTH_SOURCE=admin
MODERATION_SERVICE_DB_HOST_PORT=27054

ADMIN_PANEL_PASSWORD=$(rand_hex)
API_KEYS_ADMIN_TOKEN=$(rand_hex)
API_KEYS_VIEW_TOKEN=$(rand_hex)
ADMIN_PANEL_SECRET_KEY=$(rand_hex)
ADMINER_ACCESS_TOKEN=
ADMINER_PUBLIC_URL=/admin/db/adminer/
MONGO_EXPRESS_URL=/admin/db/external/mongo-express/
CASSANDRA_WEB_URL=/admin/db/external/cassandra-web/

# user-service email confirmation flow
USER_CONFIRM_PUBLIC_BASE_URL=http://your-backend-domain-or-ip
USER_CONFIRM_REDIRECT_URL=https://your-frontend-domain.com/
AVATAR_STORAGE_LOCATION=/var/lib/user-service/avatars
PROJECT_FILES_PATH=/var/lib/project-service/files
NGINX_SERVER_NAME=${DOMAIN}

ALLOWED_ORIGINS=https://your-frontend-domain.com
PROJECT_WS_TOKEN_SECRET=$(rand_hex)
PROJECT_WS_INTERNAL_TOKEN=$(rand_hex)
WS_TOKEN_TTL=60s
WS_TOKEN_SINGLE_USE=true
INVITE_BASE_URL=https://your-frontend-domain.com/invite
INVITE_TOKEN_TTL=72h

USER_SYNC_MODE=kafka
KAFKA_USER_SYNC_BOOTSTRAP_SERVERS=kafka-sync:9092
KAFKA_USER_SYNC_TOPIC=user-sync-topic
KAFKA_USER_SYNC_ACK_TOPIC=user-sync-response-topic
KAFKA_USER_SYNC_GROUP_ID=project-service-user-sync

CHAT_SYNC_MODE=kafka
KAFKA_CHAT_BOOTSTRAP_SERVERS=kafka-chat:9092
KAFKA_CHAT_TOPIC=chat-events
KAFKA_CHAT_GROUP_ID=project-service-chat-sync
KAFKA_CHAT_RECENT_LIMIT=20

KAFKA_EMAIL_BOOTSTRAP_SERVERS=kafka:9092
KAFKA_EMAIL_TOPIC=email-proto
SCHEMA_REGISTRY_URL=http://schema-registry:8081

CHAT_ALLOWED_ORIGINS=https://your-frontend-domain.com
CHAT_KAFKA_BROKERS=kafka-chat:9092
CHAT_PROJECT_VALIDATE_URL=http://project-service:8082/projects/internal/chats/token/validate
CHAT_PROJECT_INTERNAL_TOKEN=$(rand_hex)
CHAT_INTERNAL_TOKEN=$(rand_hex)
CHAT_WS_RATE_LIMIT=10
CHAT_WS_MAX_MESSAGE_BYTES=65536

MODERATION_ADMIN_API_KEY=$(rand_hex)
ENVFILE

  $SUDO mv /tmp/flexikanban.env "$ENV_TARGET"
  $SUDO chown "$RUN_USER":"$RUN_USER" "$ENV_TARGET"
  echo "Generated new shared/.env template"
else
  echo "shared/.env already exists, keeping current file"
fi

$SUDO chmod 600 "$ENV_TARGET"

if [[ -n "$REMOTE_KAFKA_TMP" ]]; then
  if [[ ! -f "$REMOTE_KAFKA_TMP" ]]; then
    echo "Kafka tar expected but missing on server: $REMOTE_KAFKA_TMP" >&2
    exit 1
  fi
  $SUDO mv "$REMOTE_KAFKA_TMP" "$APP_ROOT/shared/offline-images/kafka_3.7.tar"
  $SUDO chown "$RUN_USER":"$RUN_USER" "$APP_ROOT/shared/offline-images/kafka_3.7.tar"
  echo "Installed offline image tar: $APP_ROOT/shared/offline-images/kafka_3.7.tar"
fi

if [[ -n "$REMOTE_ZOOKEEPER_TMP" ]]; then
  if [[ ! -f "$REMOTE_ZOOKEEPER_TMP" ]]; then
    echo "Zookeeper tar expected but missing on server: $REMOTE_ZOOKEEPER_TMP" >&2
    exit 1
  fi
  $SUDO mv "$REMOTE_ZOOKEEPER_TMP" "$APP_ROOT/shared/offline-images/zookeeper_3.9.tar"
  $SUDO chown "$RUN_USER":"$RUN_USER" "$APP_ROOT/shared/offline-images/zookeeper_3.9.tar"
  echo "Installed offline image tar: $APP_ROOT/shared/offline-images/zookeeper_3.9.tar"
fi

if ! $SUDO docker network inspect monitoring-net >/dev/null 2>&1; then
  $SUDO docker network create monitoring-net >/dev/null
fi
if ! $SUDO docker network inspect admin-panel-net >/dev/null 2>&1; then
  $SUDO docker network create --internal admin-panel-net >/dev/null
fi

if [[ -z "$REMOTE_NGINX_TMP" || ! -f "$REMOTE_NGINX_TMP" ]]; then
  echo "Uploaded nginx template is missing: $REMOTE_NGINX_TMP" >&2
  exit 1
fi

$SUDO mv "$REMOTE_NGINX_TMP" /tmp/flexikanban.conf

SAFE_DOMAIN="$DOMAIN"
if [[ -z "$SAFE_DOMAIN" ]]; then
  SAFE_DOMAIN="_"
fi

SAFE_DOMAIN_ESCAPED="$(printf '%s' "$SAFE_DOMAIN" | sed 's/[\/&]/\\&/g')"
$SUDO sed -i -E "s@^[[:space:]]*server_name[[:space:]].*;@    server_name ${SAFE_DOMAIN_ESCAPED};@" /tmp/flexikanban.conf

$SUDO mv /tmp/flexikanban.conf /etc/nginx/sites-available/flexikanban.conf
$SUDO ln -sfn /etc/nginx/sites-available/flexikanban.conf /etc/nginx/sites-enabled/flexikanban.conf
$SUDO rm -f /etc/nginx/sites-enabled/default
$SUDO nginx -t
$SUDO systemctl enable nginx
$SUDO systemctl restart nginx

if [[ "$ENABLE_UFW" == "1" ]]; then
  $SUDO ufw allow OpenSSH
  $SUDO ufw allow 'Nginx Full'
  $SUDO ufw --force enable
  echo "UFW enabled"
else
  echo "UFW config skipped (use --enable-ufw to enable)"
fi

echo
echo "Server preparation completed:"
echo "  APP_ROOT: $APP_ROOT"
echo "  shared env: $ENV_TARGET"
echo "  nginx conf: /etc/nginx/sites-available/flexikanban.conf"
echo "  offline images dir: $APP_ROOT/shared/offline-images"
ls -lah "$APP_ROOT/shared/offline-images" || true
echo
echo "Runtime versions:"
$SUDO docker --version
$SUDO docker compose version
nginx -v || true

echo
echo "Current host resources:"
free -h || true
df -h / || true
REMOTE_SCRIPT

echo "Done."
