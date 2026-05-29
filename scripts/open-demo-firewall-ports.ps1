$ErrorActionPreference = "Stop"

$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
$isAdmin = $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)

if (-not $isAdmin) {
  Start-Process `
    -FilePath "powershell.exe" `
    -ArgumentList "-ExecutionPolicy Bypass -File `"$PSCommandPath`"" `
    -Verb RunAs
  Write-Host "Please approve the administrator prompt, then wait for the elevated window to finish."
  exit 0
}

if (-not (Get-NetFirewallRule -DisplayName "Kerberos Library Demo Ports" -ErrorAction SilentlyContinue)) {
  New-NetFirewallRule `
    -DisplayName "Kerberos Library Demo Ports" `
    -Direction Inbound `
    -Action Allow `
    -Protocol TCP `
    -LocalPort 3306,8888,9999
} else {
  Write-Host "Firewall rule already exists: Kerberos Library Demo Ports"
}
