$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

Write-Host "[run-tgs] Compiling kdc + dependencies..."
& mvn -pl kdc -am compile -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[run-tgs] Starting KDC role=TGS on 0.0.0.0:8888 ..."
& mvn -pl kdc exec:java '-Dkdc.role=tgs'
