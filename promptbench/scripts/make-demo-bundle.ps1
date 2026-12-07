# PromptBench 시연용 묶음 만들기 (Windows PowerShell)
# 사용: 프로젝트 폴더에서  powershell -ExecutionPolicy Bypass -File scripts\make-demo-bundle.ps1 [-Out C:\Users\<나>\Desktop\PromptBench-demo] [-NoEnv]
# 결과: 설치 없이 실행되는 폴더(jar + jlink 최소 JRE + start.bat/stop.bat) 와 같은 이름의 zip.
# 주의: -NoEnv 를 주지 않으면 프로젝트의 .env(API 키 포함)가 묶음에 복사됩니다. 시연 후 꼭 지우세요.
param(
  [string]$Out = (Join-Path ([Environment]::GetFolderPath('Desktop')) 'PromptBench-demo'),
  [switch]$NoEnv
)
$ErrorActionPreference = 'Stop'
$Proj = Split-Path -Parent $PSScriptRoot
Set-Location $Proj

# 1) 실행 jar
& .\gradlew.bat bootJar --console=plain -q --no-daemon
if ($LASTEXITCODE -ne 0) { throw 'bootJar 실패' }
$Jar = Join-Path $Proj 'build\libs\promptbench.jar'

# 2) jlink 할 JDK 찾기 (JAVA_HOME → PATH 의 java)
$Jdk = $env:JAVA_HOME
if (-not $Jdk -or -not (Test-Path (Join-Path $Jdk 'bin\jlink.exe'))) {
  $Jdk = ((& java -XshowSettings:properties -version 2>&1 | Select-String 'java.home').ToString().Split('=')[1]).Trim()
}
$Jlink = Join-Path $Jdk 'bin\jlink.exe'
if (-not (Test-Path $Jlink)) { throw "jlink 를 찾지 못했습니다: $Jdk" }

# Spring Boot + H2 + Tomcat + GraalJS(Truffle) 에 필요한 모듈
$Modules = 'java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,' +
  'java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,' +
  'jdk.charsets,jdk.crypto.cryptoki,jdk.localedata,jdk.management,jdk.net,jdk.unsupported,jdk.zipfs,jdk.naming.dns,' +
  'jdk.internal.vm.ci,jdk.management.agent'

# 3) 폴더 새로 만들기 (실행 중이면 먼저 stop.bat)
if (Test-Path $Out) {
  if (Test-Path (Join-Path $Out 'stop.bat')) { & cmd /c "`"$Out\stop.bat`"" | Out-Null }
  Remove-Item -Recurse -Force $Out
}
New-Item -ItemType Directory -Force -Path (Join-Path $Out 'app') | Out-Null
& $Jlink --add-modules $Modules --strip-debug --no-man-pages --no-header-files --compress=zip-6 --output (Join-Path $Out 'jre')
if ($LASTEXITCODE -ne 0) { throw 'jlink 실패' }
Copy-Item $Jar (Join-Path $Out 'app\promptbench.jar')
Copy-Item 'demo\start.bat','demo\stop.bat','demo\README-demo.txt' $Out
if (-not $NoEnv -and (Test-Path '.env')) { Copy-Item '.env' (Join-Path $Out '.env'); Write-Host '.env 를 묶음에 넣었습니다 (값은 출력하지 않음). 시연 후 꼭 지우세요.' }

# 4) zip
$Zip = "$Out.zip"
if (Test-Path $Zip) { Remove-Item -Force $Zip }
Compress-Archive -Path (Join-Path $Out '*') -DestinationPath $Zip -CompressionLevel Optimal
$size = [math]::Round((Get-Item $Zip).Length / 1MB, 1)
Write-Host "완료: $Out  /  $Zip ($size MB)"
