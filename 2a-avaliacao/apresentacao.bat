@echo off
rem Apresentacao das 3 questoes.
rem Uso: apresentacao.bat        (abre o menu)
rem      apresentacao.bat 1|2|3|T [MODO] [TRABALHADORES] (roda direto)
rem MODO: SEQUENCIAL CONCORRENTE PARALELO PARALELO_AFINIDADE TODOS
setlocal enabledelayedexpansion
chcp 65001 > nul

if "%~1"=="trabalhador" goto trabalhador

set "RAIZ=%~dp0"
set "Q12=%~dp0Questoes1e2_Sockets"
set "Q3=%~dp0Questao3_gRPC"
set "BIN=%TEMP%\ppd2_apresentacao"

rem ----- localizar o Java -----
where javac >nul 2>nul && goto java_ok
for /d %%D in ("%RAIZ%tools\jdk-*" "%RAIZ%..\tools\jdk-*") do if exist "%%~fD\bin\javac.exe" set "PATH=%%~fD\bin;!PATH!"
where javac >nul 2>nul && goto java_ok
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" set "PATH=%JAVA_HOME%\bin;!PATH!"
where javac >nul 2>nul && goto java_ok
for /d %%E in ("%USERPROFILE%\.vscode\extensions\redhat.java-*") do for /d %%J in ("%%~fE\jre\*") do if exist "%%~fJ\bin\javac.exe" set "PATH=%%~fJ\bin;!PATH!"
where javac >nul 2>nul && goto java_ok
echo [ERRO] JDK nao encontrado. Instale o JDK 17+ ou defina JAVA_HOME.
pause
exit /b 1

:java_ok
set "JOPT=-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 --enable-native-access=ALL-UNNAMED"
rem opcao que so existe em JDKs novos; esconde um aviso do Netty
java --sun-misc-unsafe-memory-access=allow -version >nul 2>nul && set "JOPT=!JOPT! --sun-misc-unsafe-memory-access=allow"

rem ----- compilar questoes 1 e 2 (em pasta temporaria) -----
echo Compilando as questoes 1 e 2...
if exist "%BIN%" rmdir /s /q "%BIN%"
mkdir "%BIN%"
pushd "%Q12%"
set "FONTES="
for /r src %%F in (*.java) do set "FONTES=!FONTES! "%%F""
javac -encoding UTF-8 -cp "lib/*" -d "%BIN%" !FONTES!
set "ERR=!ERRORLEVEL!"
popd
if not "!ERR!"=="0" (
    echo [ERRO] Falha na compilacao.
    pause
    exit /b 1
)

set "OPCAO=%~1"
if defined OPCAO (
    set "MODOSEL=%~2"
    if not defined MODOSEL set "MODOSEL=PARALELO"
    set "NC=%~3"
    if not defined NC set "NC=2"
    call :executar !OPCAO!
    goto :eof
)

:menu
echo.
echo ==================================================
echo   1 - Soma dos quadrados (sockets TCP)
echo   2 - Contagem de primos (sockets TCP)
echo   3 - gRPC (servidor + cliente)
echo   T - Todas, em sequencia
echo   S - Sair
echo ==================================================
choice /c 123TS /n /m "Escolha: "
set "ESCOLHA=!ERRORLEVEL!"
if "!ESCOLHA!"=="5" goto :eof
if "!ESCOLHA!"=="3" (
    call :executar 3
    goto menu
)
call :escolher_modo
if not defined MODOSEL goto menu
echo.
choice /c 1248V /n /m "Quantos trabalhadores? (1, 2, 4 ou 8; V volta): "
set "N=!ERRORLEVEL!"
if "!N!"=="5" goto menu
if "!N!"=="1" set "NC=1"
if "!N!"=="2" set "NC=2"
if "!N!"=="3" set "NC=4"
if "!N!"=="4" set "NC=8"
if "!ESCOLHA!"=="1" call :executar 1
if "!ESCOLHA!"=="2" call :executar 2
if "!ESCOLHA!"=="4" call :executar T
goto menu

:escolher_modo
echo.
echo ---------- Modo de execucao ----------
echo   1 - Sequencial
echo   2 - Concorrente
echo   3 - Paralelo
echo   4 - Paralelo com afinidade
echo   5 - Todos os 4, para comparar
echo   V - Voltar
echo --------------------------------------
choice /c 12345V /n /m "Escolha o modo: "
set "M=!ERRORLEVEL!"
set "MODOSEL="
if "!M!"=="1" set "MODOSEL=SEQUENCIAL"
if "!M!"=="2" set "MODOSEL=CONCORRENTE"
if "!M!"=="3" set "MODOSEL=PARALELO"
if "!M!"=="4" set "MODOSEL=PARALELO_AFINIDADE"
if "!M!"=="5" set "MODOSEL=TODOS"
exit /b

:executar
if "%1"=="1" call :questao SOMA_QUADRADOS "QUESTAO 1: SOMA DOS QUADRADOS"
if "%1"=="2" call :questao PRIMOS "QUESTAO 2: CONTAGEM DE PRIMOS"
if "%1"=="3" call :grpc
if /i "%1"=="T" (
    call :questao SOMA_QUADRADOS "QUESTAO 1: SOMA DOS QUADRADOS"
    call :questao PRIMOS "QUESTAO 2: CONTAGEM DE PRIMOS"
    call :grpc
)
exit /b

rem ==================== Questoes 1 e 2 ====================
:questao
if /i "!MODOSEL!"=="TODOS" (
    for %%M in (SEQUENCIAL CONCORRENTE PARALELO PARALELO_AFINIDADE) do (
        set "MODO=%%M"
        call :distribuido %1 %2
    )
) else (
    set "MODO=!MODOSEL!"
    call :distribuido %1 %2
)
echo.
pause
exit /b

:distribuido
echo.
echo ===== %~2  -  modo %MODO%  (N = 10^^10, trabalhadores: %NC%) =====
set /a THREADS=%NUMBER_OF_PROCESSORS% / %NC%
if !THREADS! LSS 1 set "THREADS=1"
rem cada trabalhador usa nucleos proprios (importa nos modos com afinidade)
for /l %%I in (1,1,%NC%) do (
    set /a "BASE=(%%I-1)*THREADS"
    start "Trabalhador %%I" cmd /c ""%~f0" trabalhador cliente%%I !BASE!"
)
pushd "%Q12%"
java %JOPT% -cp "%BIN%;lib/*" jcrpgpd.distribuido.Coordenador --problema %1 --n 1e10 --bloco 5e8 --clientes %NC%
popd
exit /b

:trabalhador
rem roda numa janela separada; herda JOPT, BIN, Q12, MODO e THREADS
title %~2
timeout /t 2 /nobreak >nul
cd /d "%Q12%"
echo %~2: modo %MODO%
java %JOPT% -Dorg.slf4j.simpleLogger.defaultLogLevel=error -cp "%BIN%;lib/*" jcrpgpd.distribuido.Trabalhador --host localhost --modo %MODO% --threads %THREADS% --cpu-base %~3 --nome %~2
timeout /t 5 >nul
exit /b

rem ==================== Questao 3 ====================
:grpc
echo.
echo ===== QUESTAO 3: gRPC =====
set "CPG="
if exist "%Q3%\target\exemplo-grpc.jar" (
    set "CPG=%Q3%\target\exemplo-grpc.jar"
) else (
    if exist "%USERPROFILE%\.m2\repository\io\grpc" if exist "%Q3%\target\classes\jcrpgpd\grpc\ServidorCalculo.class" (
        set "CPG=%Q3%\target\classes"
        for /r "%USERPROFILE%\.m2\repository\io\grpc" %%J in (*.jar) do set "CPG=!CPG!;%%J"
        for /r "%USERPROFILE%\.m2\repository\io\perfmark" %%J in (*.jar) do set "CPG=!CPG!;%%J"
        for /r "%USERPROFILE%\.m2\repository\com\google" %%J in (*.jar) do set "CPG=!CPG!;%%J"
        for /r "%USERPROFILE%\.m2\repository\javax\annotation" %%J in (*.jar) do set "CPG=!CPG!;%%J"
    )
)
if not defined CPG (
    echo [ERRO] Falta o jar do gRPC. Rode "mvn clean package" na pasta Questao3_gRPC.
    pause
    exit /b 1
)
start "Servidor gRPC" cmd /k java %JOPT% -cp "!CPG!" jcrpgpd.grpc.ServidorCalculo 50051
timeout /t 3 /nobreak >nul
java %JOPT% -cp "!CPG!" jcrpgpd.grpc.ClienteCalculo localhost 50051
echo.
echo Veja o log na janela "Servidor gRPC". Ao continuar, o servidor sera encerrado.
pause
powershell -NoProfile -Command "Get-NetTCPConnection -LocalPort 50051 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { $p = Get-CimInstance Win32_Process -Filter ('ProcessId=' + $_.OwningProcess); if ($p.CommandLine -like '*ServidorCalculo*') { Stop-Process -Id $p.ProcessId -Force; Stop-Process -Id $p.ParentProcessId -Force } }"
exit /b
