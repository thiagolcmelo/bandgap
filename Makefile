# The commands for a demo. Run "make" to list them.

COMPOSE := docker compose --profile app --profile postgres
# Both use port 8090, so each start makes room first.
STOP_GATEWAY := $(COMPOSE) rm --stop --force gateway gateway-postgres
# Docker refuses to start a frozen container. Does nothing if the bank isn't frozen.
UNFREEZE_BANK := docker compose unpause bank_simulator >/dev/null 2>&1 || true

.DEFAULT_GOAL := help
.PHONY: help memory postgres dev stop wipe crash pause-bank resume-bank sql logs

help: ## List these commands
	@awk -F ':.*## ' '/^[a-z-]+:.*## / {printf "  make %-12s %s\n", $$1, $$2}' $(MAKEFILE_LIST)

memory: ## Start everything, with payments in memory
	$(STOP_GATEWAY)
	@$(UNFREEZE_BANK)
	docker compose --profile app up -d --wait --build

postgres: ## Start everything, with payments in Postgres
	$(STOP_GATEWAY)
	@$(UNFREEZE_BANK)
	docker compose --profile postgres up -d --wait --build

dev: ## Start everything except the gateway, to run that from your editor
	$(STOP_GATEWAY)
	@$(UNFREEZE_BANK)
	docker compose up -d --wait bank_simulator prometheus grafana postgres postgres-exporter

stop: ## Stop everything, and keep the payments in Postgres
	$(COMPOSE) down

wipe: ## Stop everything, and delete the payments in Postgres and Docker's log
	$(COMPOSE) down --volumes

crash: ## Kill the gateway that uses Postgres, and start it again
	docker compose kill gateway-postgres
	docker compose --profile postgres up -d --wait --no-deps gateway-postgres

pause-bank: ## Freeze the bank, so that payments end as Unknown after 10 seconds
	docker compose pause bank_simulator

resume-bank: ## Let the bank answer again
	docker compose unpause bank_simulator

sql: ## Open a SQL prompt on the payments
	docker compose exec postgres psql -U gateway

logs: ## Follow the gateway's log
	$(COMPOSE) logs --follow gateway gateway-postgres
