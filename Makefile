# Thin wrappers around scripts/vpc.sh; `make help` lists everything.
S ?=

.PHONY: help up down ps check build rebuild restart logs deploy front-install front-build front-dev

help:
	@./scripts/vpc.sh help

up:
	@./scripts/vpc.sh up $(S)

down:
	@./scripts/vpc.sh down

ps:
	@./scripts/vpc.sh ps

check:
	@./scripts/vpc.sh check

build:
	@./scripts/vpc.sh build $(S)

rebuild:
	@./scripts/vpc.sh rebuild $(S)

restart:
	@./scripts/vpc.sh restart $(S)

logs:
	@./scripts/vpc.sh logs $(S)

deploy:
	@./scripts/vpc.sh deploy $(S)

front-install:
	@./scripts/vpc.sh front install

front-build:
	@./scripts/vpc.sh front build

front-dev:
	@./scripts/vpc.sh front dev
