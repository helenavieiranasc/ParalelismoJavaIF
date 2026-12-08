@echo off
chcp 65001 > nul
rem Exemplo: coordenador.bat PRIMOS 1e10 1e8 4
rem          (problema, N, tamanho do bloco, quantidade de trabalhadores aguardados)
cd /d "%~dp0"
call "%~dp0ambiente.bat"
if not exist bin call compilar.bat
set PROBLEMA=%1
if "%PROBLEMA%"=="" set PROBLEMA=SOMA_QUADRADOS
set N=%2
if "%N%"=="" set N=1e10
set BLOCO=%3
if "%BLOCO%"=="" set BLOCO=1e8
set CLIENTES=%4
if "%CLIENTES%"=="" set CLIENTES=1
java -cp "bin;lib/*" jcrpgpd.distribuido.Coordenador --problema %PROBLEMA% --n %N% --bloco %BLOCO% --clientes %CLIENTES% --checkpoint checkpoint_%PROBLEMA%_%N%_%BLOCO%.txt
pause
