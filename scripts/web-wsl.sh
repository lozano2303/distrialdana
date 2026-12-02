#!/usr/bin/env bash
# Corre los comandos de pnpm de la web desde WSL, sobre la misma carpeta de Windows.
#
# Para qué: en Windows con el Control inteligente de aplicaciones activado, los binarios nativos de Vite (rolldown)
# quedan bloqueados. En WSL se usan los de Linux, que pnpm instala junto a los de Windows (pnpm-workspace.yaml).
#
# Uso, desde Windows:  wsl -d Ubuntu --cd /mnt/c/<ruta>/distrialdana -- bash scripts/web-wsl.sh dev
#                      (también build, test, lint o typecheck)
# La web queda en http://localhost:5173 desde Windows. La API y el tiempo real siguen en Windows: desde WSL se llega
# a ellos por la IP del anfitrión, no por localhost.
set -euo pipefail

if [ -f "$HOME/.local/node/bin/node" ]; then
  export PATH="$HOME/.local/node/bin:$PATH"
fi

DISTRIALDANA_BACKEND_HOST="$(ip route show default | awk '{print $3; exit}')"
export DISTRIALDANA_BACKEND_HOST

exec pnpm "${@:-dev}"
