param([Parameter(Mandatory)][string]$Serial)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $PSScriptRoot '..\kit\sdk\platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { $adb = (Get-Command adb.exe).Source }
$remote = '/data/local/tmp/homesnap-dev3'
$target = Join-Path $PSScriptRoot ("captures\" + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $target | Out-Null
& $adb -s $Serial shell test -f "$remote/previous.log"
if ($LASTEXITCODE -eq 0) {
    & $adb -s $Serial pull "$remote/previous.log" $target
    if ($LASTEXITCODE -ne 0) { throw 'Could not copy previous.log' }
}
& $adb -s $Serial pull "$remote/events.log" $target
if ($LASTEXITCODE -ne 0) { throw 'Could not copy events.log. Check the device and helper status.' }
$stackDir = '/data/local/tmp/homesnap-dev4a'
& $adb -s $Serial shell test -f "$stackDir/stacks.log"
if ($LASTEXITCODE -ne 0) { throw 'Stack history missing. Check events.log for stack_error.' }
& $adb -s $Serial pull $stackDir $target
if ($LASTEXITCODE -ne 0) { throw 'Stack history copy failed.' }
Get-ChildItem -LiteralPath $target -Recurse -File | Select-Object FullName, Length
