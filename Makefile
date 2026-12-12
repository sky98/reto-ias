SHELL := /bin/bash
COMPOSE := docker compose
GRADLE_IMAGE := gradle:8.14.3-jdk21
GRADLE_CACHE := pagos-gradle-cache

.PHONY: help up down reset restart logs ps db test test-back test-front test-a11y build build-back build-front run-back

help:
	@echo "pagos-tarjeta — comandos"
	@echo "  make up          Levanta Postgres y el backend"
	@echo "  make down        Detiene los contenedores"
	@echo "  make reset       Borra el volumen y vuelve a sembrar"
	@echo "  make db          Levanta solo Postgres"
	@echo "  make test        Ejecuta las pruebas del backend y del frontend"
	@echo "  make test-a11y   Ejecuta la revisión automática de accesibilidad"
	@echo "  make run-back    Ejecuta el backend contra Postgres local"
	@echo "  make logs        Sigue los logs"

up:
	$(COMPOSE) up --build -d

down:
	$(COMPOSE) down

reset:
	$(COMPOSE) down -v
	$(COMPOSE) up --build -d

restart:
	$(COMPOSE) restart

logs:
	$(COMPOSE) logs -f

ps:
	$(COMPOSE) ps

db:
	$(COMPOSE) up -d db

test: test-back test-front

test-front:
	cd front && npm ci --no-audit --no-fund && npm test

test-a11y:
	cd front && npm ci --no-audit --no-fund && npm run a11y

test-back:
	$(COMPOSE) up -d --wait db
	docker run --rm --network host \
		--user "$$(id -u):$$(id -g)" \
		-e GRADLE_USER_HOME=/home/gradle/.gradle \
		-e TEST_R2DBC_URL=r2dbc:postgresql://localhost:5432/pagos \
		-e TEST_R2DBC_USERNAME=pagos \
		-e TEST_R2DBC_PASSWORD=pagos \
		-v "$(CURDIR)/back:/home/gradle/project" \
		-v "$(HOME)/.gradle-pagos:/home/gradle/.gradle" \
		-w /home/gradle/project \
		$(GRADLE_IMAGE) ./gradlew test --no-daemon

build: build-back build-front

build-front:
	cd front && npm ci --no-audit --no-fund && npm run build

build-back:
	docker run --rm \
		-e GRADLE_USER_HOME=/home/gradle/.gradle \
		-v "$(CURDIR)/back:/home/gradle/project" \
		-v "$(GRADLE_CACHE):/home/gradle/.gradle" \
		-w /home/gradle/project \
		$(GRADLE_IMAGE) ./gradlew :app-service:bootJar --no-daemon

run-back:
	docker run --rm --network host \
		-e GRADLE_USER_HOME=/home/gradle/.gradle \
		-e SPRING_R2DBC_URL=r2dbc:postgresql://localhost:5432/pagos \
		-e SPRING_R2DBC_USERNAME=pagos \
		-e SPRING_R2DBC_PASSWORD=pagos \
		-v "$(CURDIR)/back:/home/gradle/project" \
		-v "$(GRADLE_CACHE):/home/gradle/.gradle" \
		-w /home/gradle/project \
		$(GRADLE_IMAGE) ./gradlew :app-service:bootRun --no-daemon
