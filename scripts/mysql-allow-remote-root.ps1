$ErrorActionPreference = "Stop"

$mysql = Get-Command mysql -ErrorAction SilentlyContinue
if ($mysql) {
  $mysqlExe = $mysql.Source
} else {
  $mysqlExe = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
}

Get-Content -Encoding UTF8 "$PSScriptRoot\mysql-allow-remote-root.sql" | & $mysqlExe -uroot -p123456
