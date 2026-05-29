$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

mvn `
  -Dlibrary.bind.host=0.0.0.0 `
  -Dlibrary.bind.port=9999 `
  "-Djdbc.url=jdbc:mysql://192.168.129.224:3306/kerberos_library?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai" `
  -Djdbc.user=root `
  -Djdbc.password=123456 `
  -pl server -am exec:java
