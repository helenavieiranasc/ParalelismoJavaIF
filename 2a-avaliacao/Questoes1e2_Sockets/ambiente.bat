@echo off
rem Usa o javac do PATH; se nao houver, tenta o JDK portatil em ..\tools ou JAVA_HOME.
where javac >nul 2>nul
if %ERRORLEVEL% EQU 0 goto :eof
for /d %%D in ("%~dp0..\tools\jdk-*") do set "PATH=%%~fD\bin;%PATH%"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
