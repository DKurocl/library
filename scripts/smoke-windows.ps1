# Starts the installed Library.exe and proves the app itself runs, not only its launcher.
# The jpackage launcher starts a second Library.exe that hosts the JVM and the window. When the JVM cannot start,
# the launcher stays alive behind a "Failed to launch JVM" box titled Library.exe, so "still running" proves nothing.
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
    if (-not $tree) { throw 'Library exited during start' }
    if ($tree | Where-Object { $_.MainWindowTitle -eq 'Library.exe' }) { throw 'The launcher shows an error box instead of the app' }
    $app = $tree | Where-Object { $_.MainWindowTitle -eq 'Library' } | Select-Object -First 1
    if (-not $app) { throw 'No window titled Library' }
    $jvm = $app.Modules | Where-Object { $_.ModuleName -eq 'jvm.dll' }
    if (-not $jvm) { throw 'The Library window is not hosted by a JVM' }
    "Library window is up (pid $($app.Id)), JVM $($jvm.FileName)"
} finally {
    Get-Tree | Stop-Process -ErrorAction SilentlyContinue
}
