param([ValidateSet('on','off')][string]$Mode, [switch]$Quiet)
# Включает и выключает фоновые службы Apple (iTunes, iCloud). Нужны только для связи с iPhone.
$me = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
$off = [byte[]](3,0,0,0,0,0,0,0,0,0,0,0)
$approved = 'SOFTWARE\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run'
# Автозапуск iCloud у текущего пользователя отключаем так же, как это делает Диспетчер задач.
if (-not (Test-Path "HKCU:\$approved")) { New-Item "HKCU:\$approved" -Force | Out-Null }
Set-ItemProperty "HKCU:\$approved" -Name iCloudServices -Value $off -Type Binary
if (-not $me.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    $a = "-NoProfile -ExecutionPolicy Bypass -File `"$PSCommandPath`" -Mode $Mode"
    if ($Quiet) { $a += ' -Quiet' }
    Start-Process powershell.exe -Verb RunAs -ArgumentList $a -Wait
    exit
}
$services = 'Apple Mobile Device Service', 'Bonjour Service'
if (-not (Test-Path "HKLM:\$approved")) { New-Item "HKLM:\$approved" -Force | Out-Null }
Set-ItemProperty "HKLM:\$approved" -Name iTunesHelper -Value $off -Type Binary
foreach ($s in $services) { Set-Service -Name $s -StartupType Manual }
if ($Mode -eq 'on') {
    foreach ($s in $services) { Start-Service -Name $s }
    Write-Host 'Готово: службы Apple включены, можно подключать iPhone.' -ForegroundColor Green
} else {
    Get-Process | Where-Object { $_.Path -like 'C:\Program Files*\Common Files\Apple\*' -or $_.Path -like 'C:\Program Files\iTunes\*' } |
        Where-Object { $_.Name -ne 'AppleMobileDeviceService' } | Stop-Process -Force -Confirm:$false
    foreach ($s in $services) { Stop-Service -Name $s -Force }
    Write-Host 'Готово: iTunes, iCloud и службы Apple выключены.' -ForegroundColor Green
}
if (-not $Quiet) { Start-Sleep 3 }
