# R49: Installs the newest passing Blip build on a phone connected over adb.
# Usage: powershell -File tools\install-latest.ps1 [-Branch <branch>]
# Needs: gh (signed in), Android platform-tools. Builds share one signing key (R41), so this updates in place.
param(
  [string]$Repo = "jpat-12/CSCN375-PlaneCatcher",
  [string]$Branch = ""
)
$ErrorActionPreference = "Stop"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }

# Find a phone; if none, try Wireless debugging devices advertised over mDNS.
$dev = (& $adb devices) | Select-String "\tdevice$" | Select-Object -First 1
if (-not $dev) {
  $svc = (& $adb mdns services) | Select-String "_adb-tls-connect" | Select-Object -First 1
  if ($svc) { & $adb connect ($svc.ToString().Split()[-1]) | Out-Null }
  $dev = (& $adb devices) | Select-String "\tdevice$" | Select-Object -First 1
}
if (-not $dev) { Write-Host "No phone connected. Turn on Wireless debugging on the phone and try again."; exit 1 }
$serial = $dev.ToString().Split("`t")[0]

# Newest passing push build (optionally on one branch).
$ghArgs = @("run", "list", "-R", $Repo, "-w", "Android build", "-s", "success", "-e", "push", "-L", "1", "--json", "databaseId,headBranch,displayTitle")
if ($Branch) { $ghArgs += @("-b", $Branch) }
$run = ((& gh @ghArgs) -join "`n" | ConvertFrom-Json) | Select-Object -First 1
if ($LASTEXITCODE -ne 0 -or -not $run) { Write-Host "No passing build found."; exit 1 }
Write-Host "Build $($run.databaseId) on $($run.headBranch): $($run.displayTitle)"

$dir = Join-Path $env:TEMP "blip-apk-$($run.databaseId)"
if (-not (Test-Path $dir)) {
  & gh run download $run.databaseId -R $Repo -D $dir
  if ($LASTEXITCODE -ne 0) { Remove-Item $dir -Recurse -Force -ErrorAction SilentlyContinue; Write-Host "Download failed."; exit 1 }
}
$apk = Get-ChildItem $dir -Recurse -Filter *.apk | Select-Object -First 1 -ExpandProperty FullName
if (-not $apk) { Write-Host "No APK in build $($run.databaseId)."; exit 1 }

Write-Host "Installing $(Split-Path $apk -Leaf) on $serial"
$out = (& $adb -s $serial install -r $apk 2>&1) -join "`n"
Write-Host $out
if ($LASTEXITCODE -ne 0 -or $out -notmatch "Success") {
  if ($out -match "VERSION_DOWNGRADE") {
    Write-Host "The phone has a newer version than this build. Pass -Branch <branch> to pick the branch you want."
  }
  exit 1
}
& $adb -s $serial shell monkey -p com.planecatcher -c android.intent.category.LAUNCHER 1 | Out-Null
& $adb -s $serial shell dumpsys package com.planecatcher | Select-String "versionName"
