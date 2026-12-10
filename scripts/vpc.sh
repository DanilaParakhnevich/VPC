#!/usr/bin/env bash
# Build / rebuild / operate the VPC stack without remembering docker compose flags.
set -euo pipefail

SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
cd "$(dirname "$SELF")/.."

GREEN='\033[0;32m'; YELLOW='\033[1;33m'; RED='\033[0;31m'; NC='\033[0m'
say() { printf "${GREEN}==>${NC} %s\n" "$*"; }
warn() { printf "${YELLOW}!!${NC} %s\n" "$*"; }
die() { printf "${RED}ERROR:${NC} %s\n" "$*" >&2; exit 1; }

[ -f docker-compose.yml ] || die "run from the VPC repo root (docker-compose.yml not found)"
[ -f .env ] || die ".env not found — copy .env.example or restore .env first"

FRONTEND_DIR="${FRONTEND_DIR:-../VPC-front}"

run_front() {
  shift
  [ -d "$FRONTEND_DIR" ] || die "frontend directory not found: $FRONTEND_DIR (set FRONTEND_DIR=...)"
  cd "$FRONTEND_DIR"
  case "${1:-install}" in
    install) say "npm install"; npm install --no-audit --no-fund ;;
    build)   say "typecheck"; npm run typecheck; say "build"; npm run build ;;
    dev)     port="${2:-5174}"; say "vite dev on 0.0.0.0:$port"; exec npx vite --host 0.0.0.0 --port "$port" ;;
    *)       die "front expects: install | build | dev [port]" ;;
  esac
}

# Frontend runs as the normal user; everything else needs docker.
if [[ "${1:-}" == "front" ]]; then run_front "$@"; exit 0; fi

if ! docker info >/dev/null 2>&1; then
  [ "${VPC_UNDER_SUDO:-0}" = "1" ] && die "docker is still not accessible as root"
  # Re-exec the whole script under sudo once (keeps the sudo timestamp out of the loop).
  if [ -t 0 ]; then
    exec sudo env VPC_UNDER_SUDO=1 bash "$SELF" "$@"
  else
    exec sudo -S env VPC_UNDER_SUDO=1 bash "$SELF" "$@"
  fi
fi

dc() { docker compose "$@"; }

env_value() { # env_value NAME -> value from .env or empty
  local name="$1"
  sed -n "s/^${name}=//p" .env | tail -1
}

services() { dc config --services 2>/dev/null; }

require_services() {
  local known; known=" $(services | tr '\n' ' ') "
  local svc
  for svc in "$@"; do
    [[ "$known" == *" $svc "* ]] || die "unknown service '$svc' — available:$(services | sed 's/^/ /' | tr '\n' ' ')"
  done
}

usage() {
  cat <<'EOF'
Usage: ./scripts/vpc.sh <command> [args]

Stacks
  up [svc...]              start everything (or listed services) in the background
  down                     stop and remove containers (keeps volumes and /mnt/data)
  ps                       container status
  check                    stack status + gateway/ASR health + disk usage of the data dir

Build
  build [--no-cache] [svc...]   build images (all or listed); --no-cache wipes layer cache
  rebuild [svc...]              build + recreate listed services now (default: gateway-service)
  restart <svc...>              restart containers without rebuilding
  logs [svc]                   follow logs (all services when omitted)

Deploy
  deploy [--no-cache] [svc...]  git pull --ff-only, rebuild, up -d

Frontend (FRONTEND_DIR, default ../VPC-front)
  front install            npm install
  front build              npm run typecheck && npm run build
  front dev [port]         vite dev server (--host 0.0.0.0, default 5174; nginx serves 5173 on the server)

Examples
  ./scripts/vpc.sh rebuild gateway-service
  ./scripts/vpc.sh build --no-cache asr-service
  ./scripts/vpc.sh rebuild            # rebuild gateway only
  S=music-service make rebuild        # Makefile wrapper

Notes
  - images: gateway-service, user-service, music-service, media-service,
    video-service, photo-service, asr-service (all built by `build`)
  - infrastructure (broker, *-db, seaweedfs) pulls images instead of building
  - S3 data is a bind mount: ${SEAWEEDFS_DATA_PATH:-/mnt/data}; `down` never deletes it
EOF
}

case "${1:-help}" in
  up)
    shift; [[ $# -gt 0 ]] && require_services "$@"
    say "starting ${*:-the whole stack}"
    dc up -d "$@" ;;
  down)
    say "stopping the stack (volumes and media stay on disk)"
    dc down ;;
  ps|status)
    dc ps ;;
  check)
    dc ps || true
    echo
    say "gateway health"
    curl -fsS -u "$(env_value GATEWAY_ACTUATOR_USER):$(env_value GATEWAY_ACTUATOR_PASSWORD)" \
      "http://localhost:$(env_value GATEWAY_SERVICE_SERVER_PORT || echo 8080)/actuator/health" \
      || warn "gateway is not answering /actuator/health"
    echo
    say "asr health"
    curl -fsS "http://localhost:$(env_value ASR_SERVICE_SERVER_PORT || echo 8087)/health" \
      || warn "asr-service is not answering /health"
    echo
    say "SeaweedFS data disk"
    df -h "$(env_value SEAWEEDFS_DATA_PATH || echo /mnt/data)" | tail -1 ;;
  build)
    shift; NO_CACHE=""
    if [[ "${1:-}" == "--no-cache" ]]; then NO_CACHE="--no-cache"; shift; fi
    [[ $# -gt 0 ]] && require_services "$@"
    say "building ${*:-all buildable services}${NO_CACHE:+ (no cache)}"
    dc build $NO_CACHE "$@" ;;
  rebuild)
    shift; [[ $# -eq 0 ]] && set -- gateway-service
    require_services "$@"
    say "rebuild + recreate: $*"
    dc up -d --build --force-recreate "$@" ;;
  restart)
    shift; [[ $# -eq 0 ]] && die "restart needs at least one service, e.g. ./scripts/vpc.sh restart gateway-service"
    require_services "$@"
    say "restarting: $*"
    dc restart "$@" ;;
  logs)
    shift
    if [[ $# -gt 0 ]]; then require_services "$1"; fi
    dc logs -f --tail=200 "$@" ;;
  deploy)
    shift; NO_CACHE=""
    if [[ "${1:-}" == "--no-cache" ]]; then NO_CACHE="--no-cache"; shift; fi
    [[ $# -gt 0 ]] && require_services "$@"
    say "git pull --ff-only"
    git pull --ff-only
    say "building ${*:-all buildable services}${NO_CACHE:+ (no cache)}"
    dc build $NO_CACHE "$@"
    say "bringing the stack up"
    dc up -d "$@" ;;
  front)
    run_front "$@" ;;
  help|-h|--help) usage ;;
  *) usage; die "unknown command: $1" ;;
esac
