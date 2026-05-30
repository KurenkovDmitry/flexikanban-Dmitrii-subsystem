CHAT_SERVICE_DIR := chat-service
SHELL := /bin/bash
DOCKER ?= docker
COMPOSE ?= $(DOCKER) compose
COMPOSE_FILE ?= docker-compose.yml
MONITORING_COMPOSE_FILE ?= docker-compose-monitoring.yml
LOAD_IMAGES_SCRIPT := scripts/load-offline-images.sh
ENSURE_NETWORK_SCRIPT := scripts/ensure-network.sh
NETWORK_NAME ?= monitoring-net
PYTHON ?= python3
.DEFAULT_GOAL := help

.PHONY: help load-images ensure-network up up-admin up-only-user-and-email down down-all restart logs ps
.PHONY: monitoring-up monitoring-down monitoring-logs
.PHONY: chat-build chat-run chat-proto chat-tidy chat-lint chat-clean compose-up compose-down compose-logs chat-cassandra
.PHONY: admin-panel-docker admin-panel-down

help: ## Show available make targets
	@echo "Available targets:" && echo && \
	grep -E '^[a-zA-Z0-9_-]+:.*##' $(MAKEFILE_LIST) | \
	awk 'BEGIN { FS = ":.*##" } { printf "  %-24s %s\n", $$1, $$2 }'

load-images: ## Load optional tarball images for Kafka/Zookeeper when present
	DOCKER_CMD=$(DOCKER) $(LOAD_IMAGES_SCRIPT)

ensure-network: ## Ensure external docker network exists (defaults to monitoring-net)
	DOCKER_CMD=$(DOCKER) $(ENSURE_NETWORK_SCRIPT) $(NETWORK_NAME)

up: load-images ensure-network ## Build and start main production stack
	$(COMPOSE) -f $(COMPOSE_FILE) up -d --build

up-admin: load-images ensure-network ## Build and start stack with admin-panel + adminer
	$(COMPOSE) --profile admin -f $(COMPOSE_FILE) up -d --build

up-only-user-and-email: ensure-network ## Run only user + email blocks
		$(COMPOSE) -f $(COMPOSE_FILE) up -d --build \
			zookeeper \
			kafka \
			kafka-sync \
			schema-registry \
			user-service-db \
			email-service \
			email-sender \
			user-service

chat-build: ## Build the Go chat service
	$(MAKE) -C $(CHAT_SERVICE_DIR) build

chat-run: ## Run the chat service locally
	$(MAKE) -C $(CHAT_SERVICE_DIR) run

chat-proto: ## Generate protobuf stubs for the chat service
	$(MAKE) -C $(CHAT_SERVICE_DIR) proto

chat-tidy: ## Resolve Go module dependencies
	$(MAKE) -C $(CHAT_SERVICE_DIR) tidy

chat-clean: ## Remove build artifacts
	$(MAKE) -C $(CHAT_SERVICE_DIR) clean

chat-lint: ## Run go vet on chat service
	$(MAKE) -C $(CHAT_SERVICE_DIR) lint

compose-up: ensure-network ## Launch chat block infrastructure quickly
	$(COMPOSE) -f $(COMPOSE_FILE) up -d --build zookeeper kafka-sync kafka-chat cassandra project-service chat-service

compose-down: ## Stop chat quick-start stack
	$(COMPOSE) -f $(COMPOSE_FILE) stop chat-service project-service cassandra kafka-chat kafka-sync zookeeper

compose-logs: ## Tail docker-compose logs
	$(COMPOSE) -f $(COMPOSE_FILE) logs -f

chat-cassandra: ## Call chat-service schema init endpoint
	curl -X POST http://localhost:8086/internal/schema

down: ## Stop and remove the main application stack containers
	$(COMPOSE) -f $(COMPOSE_FILE) down

down-all: ## Stop full stack including admin profile services
	$(COMPOSE) --profile admin -f $(COMPOSE_FILE) down

restart: ## Recreate the main stack (down + up)
	$(COMPOSE) -f $(COMPOSE_FILE) down
	$(MAKE) up

logs: ## Follow logs from the main stack
	$(COMPOSE) -f $(COMPOSE_FILE) logs -f

ps: ## Show container status for the main stack
	$(COMPOSE) -f $(COMPOSE_FILE) ps

monitoring-up: ensure-network ## Launch monitoring stack (Prometheus, Grafana, etc.)
	$(COMPOSE) -f $(MONITORING_COMPOSE_FILE) up -d --build

monitoring-down: ## Stop monitoring stack
	$(COMPOSE) -f $(MONITORING_COMPOSE_FILE) down

monitoring-logs: ## Tail logs for monitoring stack
	$(COMPOSE) -f $(MONITORING_COMPOSE_FILE) logs -f

admin-panel-docker: ## Start admin-panel and adminer (--profile admin)
	@bash -lc 'set -a; [ -f .env ] && source .env; \
		: "$${ADMIN_PANEL_PASSWORD:?export ADMIN_PANEL_PASSWORD перед запуском}"; \
		: "$${API_KEYS_ADMIN_TOKEN:?export API_KEYS_ADMIN_TOKEN перед запуском}"; \
		echo "Запуск admin-panel и adminer..."; \
		$(COMPOSE) --profile admin -f $(COMPOSE_FILE) up -d --build admin-panel adminer; \
		echo "Admin-panel: http://localhost:8090"; \
		echo "Adminer:     http://localhost:8091"'

admin-panel-down: ## Stop and remove admin-panel + adminer only
	$(COMPOSE) --profile admin -f $(COMPOSE_FILE) stop admin-panel adminer || true
	$(COMPOSE) --profile admin -f $(COMPOSE_FILE) rm -f admin-panel adminer || true
