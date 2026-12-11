#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .github/workflows
cp WORKFLOW_GITHUB_ACTIONS.txt .github/workflows/android.yml
echo 'Listo: .github/workflows/android.yml creado.'
echo 'Ahora sube tambien la carpeta .github usando Git o GitHub CLI.'
