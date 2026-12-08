@echo off
chcp 65001 > nul
rem Exemplo: trabalhador.bat 192.168.0.10 PARALELO_AFINIDADE 8
rem          (IP do coordenador, modo, threads)
rem Modos: SEQUENCIAL | CONCORRENTE | PARALELO | PARALELO_AFINIDADE | FORKJOIN
cd /d "%~dp0"
call "%~dp0ambiente.bat"
if not exist bin call compilar.bat
set HOST=%1
if "%HOST%"=="" set HOST=localhost
set MODO=%2
if "%MODO%"=="" set MODO=PARALELO
set THREADS=%3
if "%THREADS%"=="" set THREADS=%NUMBER_OF_PROCESSORS%
java -cp "bin;lib/*" -Dorg.slf4j.simpleLogger.defaultLogLevel=error jcrpgpd.distribuido.Trabalhador --host %HOST% --modo %MODO% --threads %THREADS% --nome %COMPUTERNAME%
pause
