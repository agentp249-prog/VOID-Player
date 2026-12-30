param($label)
$pkg="com.voidplayer.music"
function ProbeDevice {adb -s emulator-5580 @args}
$log="$PSScriptRoot/$label.txt"
ProbeDevice shell am force-stop $pkg
ProbeDevice shell am start -W -n com.voidplayer.music/.MainActivity | Set-Content $log
Start-Sleep -Seconds 6
$trip="input tap 356 1433; sleep 0.65; input tap 568 1433; sleep 0.65; input tap 142 1433; sleep 0.65; "
ProbeDevice shell "$trip"
ProbeDevice shell dumpsys gfxinfo $pkg reset |Out-Null
ProbeDevice shell ($trip*5)
ProbeDevice shell dumpsys gfxinfo $pkg |Select-String 'Total frames|Janky frames|percentile:|Missed Vsync|Slow UI thread|Slow bitmap|Slow issue|GPU HISTOGRAM' |Where-Object {$_ -notmatch "HISTOGRAM"}|ForEach-Object Line |Add-Content $log
ProbeDevice shell dumpsys meminfo $pkg |Select-String "TOTAL PSS|Java Heap:|Native Heap:" |ForEach-Object Line|Add-Content $log
Get-Content $log
