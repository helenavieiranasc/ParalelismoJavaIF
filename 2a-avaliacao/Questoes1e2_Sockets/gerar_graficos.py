"""Gera os gráficos de desempenho a partir dos CSVs produzidos por jcrpgpd.benchmark.Benchmark."""
import csv
import os

import matplotlib.pyplot as plt
import numpy as np

PASTA = "resultados"
ARQUIVOS = {
    "Questão 1 — Soma dos quadrados": "resultados_soma_quadrados.csv",
    "Questão 2 — Contagem de primos": "resultados_primos.csv",
    "Questão 1 — Soma dos quadrados, carga maior (modos paralelos)": "resultados_soma_quadrados_carga_maior.csv",
    "Questão 2 — Contagem de primos, carga maior (modos paralelos)": "resultados_primos_carga_maior.csv",
}
MODOS = ["SEQUENCIAL", "CONCORRENTE", "PARALELO", "PARALELO_AFINIDADE", "FORKJOIN"]
ROTULOS = {
    "SEQUENCIAL": "Sequencial (1 thread/cliente)",
    "CONCORRENTE": "Concorrente (T threads em 1 núcleo)",
    "PARALELO": "Paralelo (Executor) sem afinidade",
    "PARALELO_AFINIDADE": "Paralelo (Executor) com afinidade",
    "FORKJOIN": "Paralelo Fork/Join",
}
CORES = {"SEQUENCIAL": "#7f7f7f", "CONCORRENTE": "#e3a21a", "PARALELO": "#1f77b4",
         "PARALELO_AFINIDADE": "#d62728", "FORKJOIN": "#2ca02c"}


def ler(caminho):
    with open(caminho, encoding="utf-8") as f:
        return list(csv.DictReader(f))


def grafico(titulo, linhas, saida):
    clientes = sorted({int(l["Clientes"]) for l in linhas})
    n = int(linhas[0]["N"])
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(14, 5.2))
    fig.suptitle(f"{titulo} (N = {n:.0e})", fontsize=14, fontweight="bold")

    presentes = [m for m in MODOS if any(l["Modo"] == m for l in linhas)]
    largura = 0.8 / len(presentes)
    x = np.arange(len(clientes))
    for i, modo in enumerate(presentes):
        tempos = []
        for c in clientes:
            m = [l for l in linhas if l["Modo"] == modo and int(l["Clientes"]) == c]
            tempos.append(float(m[0]["TempoMs"]) / 1000 if m else 0)
        desloc = (i - (len(presentes) - 1) / 2) * largura
        barras = ax1.bar(x + desloc, tempos, largura, label=ROTULOS[modo], color=CORES[modo])
        ax1.bar_label(barras, fmt="%.1f", fontsize=7, padding=2)
    ax1.set_xticks(x, [str(c) for c in clientes])
    ax1.set_xlabel("Quantidade de clientes (trabalhadores)")
    ax1.set_ylabel("Tempo (s)")
    ax1.set_title("Tempo de execução")
    ax1.grid(True, axis="y", linestyle=":", alpha=0.6)
    ax1.legend(fontsize=8)

    for modo in MODOS:
        pts = sorted((int(l["Clientes"]), float(l["Speedup"])) for l in linhas if l["Modo"] == modo)
        if pts:
            ax2.plot([p[0] for p in pts], [p[1] for p in pts], "o-", lw=2, label=ROTULOS[modo], color=CORES[modo])
    ax2.set_xscale("log", base=2)
    ax2.set_xticks(clientes, [str(c) for c in clientes])
    ax2.set_xlabel("Quantidade de clientes (trabalhadores)")
    # bateria só com modos paralelos e sem --base-ms: a base é o próprio paralelo com 1 cliente
    base_paralela = any(l["Modo"] == "PARALELO" and l["Clientes"] == "1" and float(l["Speedup"]) == 1.0
                        for l in linhas)
    base, nome = ("T_par", "paralelo sem afinidade") if base_paralela else ("T_seq", "sequencial")
    ax2.set_ylabel(f"Speedup ({base},1 cliente / T)")
    ax2.set_title(f"Speedup em relação a 1 cliente {nome}")
    ax2.grid(True, linestyle=":", alpha=0.6)
    ax2.legend(fontsize=8)

    plt.tight_layout()
    plt.savefig(saida, dpi=200)
    plt.close(fig)
    print("Gráfico salvo em", saida)


if __name__ == "__main__":
    for titulo, arq in ARQUIVOS.items():
        caminho = os.path.join(PASTA, arq)
        if os.path.exists(caminho):
            grafico(titulo, ler(caminho), os.path.join(PASTA, arq.replace(".csv", ".png")))
        else:
            print("Não encontrado:", caminho)
