$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

Write-Host "[run-server] Compiling server + dependencies..."
& mvn -pl server -am compile -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[run-server] Starting Library Server on 0.0.0.0:9999 ..."
& mvn -pl server exec:java
