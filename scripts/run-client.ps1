$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

Write-Host "[run-client] Compiling client + dependencies..."
& mvn -pl client -am compile -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[run-client] Starting Swing client..."
& mvn -pl client exec:java
