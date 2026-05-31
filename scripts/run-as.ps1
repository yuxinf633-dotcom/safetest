$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

# 多模块 reactor 下 exec:java 会误跑父 POM；先 compile 依赖，再只对 kdc 模块 exec
Write-Host "[run-as] Compiling kdc + dependencies..."
& mvn -pl kdc -am compile -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "[run-as] Starting KDC role=AS on 0.0.0.0:8888 ..."
& mvn -pl kdc exec:java '-Dkdc.role=as'
