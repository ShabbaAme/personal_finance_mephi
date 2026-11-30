@echo off
setlocal
set "MVNW_BASE=%~dp0"
set "MVNW_VERSION=3.9.9"
set "MVNW_HOME=%MVNW_BASE%.mvn\apache-maven-%MVNW_VERSION%"
if exist "%MVNW_HOME%\bin\mvn.cmd" goto run
powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; [Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; $root=Join-Path $env:MVNW_BASE '.mvn'; New-Item -ItemType Directory -Force $root | Out-Null; $work=Join-Path $root ('.maven-bootstrap.'+[guid]::NewGuid()); New-Item -ItemType Directory $work | Out-Null; try { $archive=Join-Path $work 'maven.tar.gz'; $url='https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.tar.gz'; Invoke-WebRequest -UseBasicParsing $url -OutFile $archive; $expected='a555254d6b53d267965a3404ecb14e53c3827c09c3b94b5678835887ab404556bfaf78dcfe03ba76fa2508649dca8531c74bca4d5846513522404d48e8c4ac8b'; if ((Get-FileHash -Algorithm SHA512 $archive).Hash.ToLowerInvariant() -ne $expected) { throw 'Maven SHA-512 mismatch' }; tar -xzf $archive -C $work; if ($LASTEXITCODE -ne 0) { throw 'Unable to extract Maven (tar required)' }; if (-not (Test-Path (Join-Path $env:MVNW_HOME 'bin/mvn.cmd'))) { Move-Item (Join-Path $work 'apache-maven-3.9.9') $env:MVNW_HOME } } finally { Remove-Item -Recurse -Force $work }"
if errorlevel 1 exit /b 1
:run
call "%MVNW_HOME%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
