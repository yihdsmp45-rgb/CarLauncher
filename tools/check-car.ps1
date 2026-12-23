# 차량 내비 점검 (읽기 전용): 설치·설정 변경·차량 명령은 하지 않는다. 결과는 이 PC의 result 폴더에만 저장한다.
param([string]$Ip)
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { Write-Host "adb를 찾지 못했습니다: $adb"; exit 1 }
if (-not $Ip) { $Ip = Read-Host 'NEMESIS 화면에 나온 IP 주소 (USB로 연결했으면 그냥 엔터)' }
if ($Ip) {
    if ($Ip -notmatch ':') { $Ip = "${Ip}:5555" }
    & $adb connect $Ip
    $target = $Ip
} else {
    $found = @(& $adb devices | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split '\t')[0] })
    if ($found.Count -ne 1) { Write-Host "연결된 장치가 $($found.Count)대입니다. 차량 내비 한 대만 연결하고 다시 실행하세요."; exit 1 }
    $target = $found[0]
}
$state = & $adb -s $target get-state
if ($state -ne 'device') { Write-Host '내비에 연결하지 못했습니다. ADB가 켜졌는지, 같은 와이파이인지 확인하세요.'; exit 1 }

$out = Join-Path $PSScriptRoot ('result\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $out | Out-Null
function Save-Shell([string]$Name, [string]$Command) {
    Write-Host "  $Name"
    & $adb -s $target shell $Command | Out-File -Encoding utf8 (Join-Path $out "$Name.txt")
}
Write-Host '1/2 기본 정보를 읽습니다.'
# 일련번호 같은 고유값을 빼려고 필요한 속성만 읽는다
Save-Shell 'android' 'for k in ro.build.version.release ro.build.version.sdk ro.product.cpu.abi ro.product.model ro.sf.lcd_density; do echo $k=$(getprop $k); done'
Save-Shell 'screen' 'dumpsys window displays'
Save-Shell 'packages' 'pm list packages -f'
Save-Shell 'features' 'pm list features'
Save-Shell 'services' 'service list'
Save-Shell 'running' 'dumpsys activity services'
Save-Shell 'package-detail' 'dumpsys package'

Write-Host ''
Write-Host '2/2 음성 명령을 기록합니다. 엔터를 누른 뒤 40초 안에 차에서 차례로 말해 주세요.'
Write-Host '    "에어컨 켜 줘"  ->  "온도 22도로 해 줘"  ->  "에어컨 꺼 줘"'
Read-Host '    준비되면 엔터' | Out-Null
$log = Join-Path $out 'voice-log.txt'
$p = Start-Process $adb -ArgumentList '-s', $target, 'logcat', '-v', 'time' -RedirectStandardOutput $log -NoNewWindow -PassThru
Start-Sleep 40
if (-not $p.HasExited) { $p.Kill() }
if ($Ip) { & $adb disconnect $target | Out-Null }
Write-Host "끝났습니다. 결과: $out"
