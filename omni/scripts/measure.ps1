# Measures a built Omni: tray only, idle in the tray, window open, idle with the window, window closed, reopened.
# Only the Omni at -Exe is touched (the installed Kotlin Omni.exe has the same process name). Stops it at the end.
param([string]$Exe = 'C:\Users\dkurocl\.cache\omni-target\release\omni.exe')
function Get-Omni { Get-Process omni -ErrorAction SilentlyContinue | Where-Object Path -eq $Exe }
function Show-Omni([string]$when) {
    foreach ($x in @(Get-Omni)) { "{0,-14} {1} MB working set, {2} MB private, CPU {3:N2}s, window '{4}'" -f $when, [int]($x.WorkingSet64/1MB), [int]($x.PrivateMemorySize64/1MB), $x.CPU, $x.MainWindowTitle }
}
function Idle([int]$seconds, [string]$what) { $p = Get-Omni; $c = $p.CPU; Start-Sleep $seconds; $p.Refresh(); "{0} idle {1}s: CPU {2:N3}s" -f $what, $seconds, ($p.CPU - $c) }
Get-Omni | Stop-Process
Start-Process $Exe -ArgumentList '--tray'; Start-Sleep 4; Show-Omni 'tray'; Idle 30 'tray'
Start-Process $Exe; Start-Sleep 4; Show-Omni 'window open'; Idle 10 'window'
"processes: $(@(Get-Omni).Count) (a second start must not leave a second Omni)"
$null = (Get-Omni).CloseMainWindow(); Start-Sleep 5; Show-Omni 'window closed'
Start-Process $Exe; Start-Sleep 3; Show-Omni 'reopened'
$null = (Get-Omni).CloseMainWindow(); Start-Sleep 5; Show-Omni 'closed again'
Get-Omni | Stop-Process
