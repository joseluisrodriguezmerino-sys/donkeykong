# Ejecuta este archivo desde la carpeta principal del proyecto.
# Crea la carpeta oculta .github y coloca dentro el workflow de compilacion.
$ErrorActionPreference = 'Stop'
$workflowDir = Join-Path $PSScriptRoot '.github/workflows'
New-Item -ItemType Directory -Force -Path $workflowDir | Out-Null
Copy-Item (Join-Path $PSScriptRoot 'WORKFLOW_GITHUB_ACTIONS.txt') (Join-Path $workflowDir 'android.yml') -Force
Write-Host 'Listo: .github/workflows/android.yml creado.' -ForegroundColor Green
Write-Host 'Ahora sube tambien la carpeta .github usando Git, GitHub Desktop o GitHub CLI.'
