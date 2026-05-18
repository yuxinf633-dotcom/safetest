# 在 PowerShell 中导入 schema（避免 "<" 重定向与编码问题）
$ErrorActionPreference = "Stop"
$schema = Join-Path $PSScriptRoot "schema.sql"
$mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
if (-not (Test-Path $mysql)) {
    $mysql = (Get-Command mysql -ErrorAction SilentlyContinue).Source
}
if (-not $mysql) {
    Write-Error "找不到 mysql.exe，请修改 import.ps1 中的路径"
}
$schemaUnix = ($schema -replace '\\', '/')
Write-Host "执行: source $schemaUnix"
& $mysql -u root -p --default-character-set=utf8mb4 -e "source $schemaUnix"
