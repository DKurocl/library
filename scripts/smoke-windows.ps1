# Starts the installed Omni.exe and proves the app itself runs, not only its launcher.
# The jpackage launcher starts a second Omni.exe that hosts the JVM and the window. When the JVM cannot start,
# the launcher stays alive behind a "Failed to launch JVM" box titled Omni.exe, so "still running" proves nothing.
param([Parameter(Mandatory)][string]$Exe)
$ErrorActionPreference = 'Stop'
$launcher = Start-Process $Exe -PassThru
function Get-Tree {
    $ids = @($launcher.Id)
    Get-CimInstance Win32_Process | Where-Object { $_.ParentProcessId -eq $launcher.Id } | ForEach-Object { $ids += $_.ProcessId }
    $ids | ForEach-Object { Get-Process -Id $_ -ErrorAction SilentlyContinue }
}
try {
    Start-Sleep -Seconds 15
    $tree = @(Get-Tree)
    if (-not $tree) { throw 'Omni exited during start' }
    if ($tree | Where-Object { $_.MainWindowTitle -eq 'Omni.exe' }) { throw 'The launcher shows an error box instead of the app' }
    $app = $tree | Where-Object { $_.MainWindowTitle -eq 'Omni' } | Select-Object -First 1
    if (-not $app) { throw 'No window titled Omni' }
    $jvm = $app.Modules | Where-Object { $_.ModuleName -eq 'jvm.dll' }
    if (-not $jvm) { throw 'The Omni window is not hosted by a JVM' }
    "Omni window is up (pid $($app.Id)), JVM $($jvm.FileName)"
} finally {
    Get-Tree | Stop-Process -ErrorAction SilentlyContinue
}
