$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot

mvn `
  -Dkdc.role=tgs `
  -Dkdc.bind.host=0.0.0.0 `
  -Dkdc.bind.port=8888 `
  "-Djdbc.url=jdbc:mysql://192.168.129.224:3306/kerberos_library?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai" `
  -Djdbc.user=root `
  -Djdbc.password=123456 `
  -pl kdc -am exec:java
