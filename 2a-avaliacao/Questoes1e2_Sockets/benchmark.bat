@echo off
chcp 65001 > nul
rem Roda a bateria completa (1, 2, 4 e 8 clientes x 5 modos) das duas questoes e gera os graficos.
cd /d "%~dp0"
call "%~dp0ambiente.bat"
call compilar.bat || exit /b 1
if not exist resultados mkdir resultados

echo ===== QUESTAO 1: SOMA DOS QUADRADOS =====
java -cp "bin;lib/*" jcrpgpd.benchmark.Benchmark --problema SOMA_QUADRADOS --n 2e10 --bloco 156250000 --repeticoes 2 --csv resultados/resultados_soma_quadrados.csv

echo ===== QUESTAO 2: CONTAGEM DE PRIMOS =====
java -cp "bin;lib/*" jcrpgpd.benchmark.Benchmark --problema PRIMOS --n 1e10 --bloco 78125000 --repeticoes 2 --csv resultados/resultados_primos.csv

python gerar_graficos.py
pause
