@echo off
chcp 65001 > nul
cd /d "%~dp0"
call "%~dp0ambiente.bat"
echo Compilando...
if exist bin rmdir /s /q bin
dir /s /b src\*.java > fontes.txt
javac -encoding UTF-8 -cp "lib/*" -d bin @fontes.txt
set ERR=%ERRORLEVEL%
del fontes.txt
if %ERR% NEQ 0 (
    echo [ERRO] Falha na compilacao.
    exit /b %ERR%
)
echo Compilado com sucesso em .\bin
