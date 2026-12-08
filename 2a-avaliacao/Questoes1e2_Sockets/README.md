# 2ª Avaliação de JCRPGPD: Questões 1 e 2

**Soma dos quadrados e contagem de primos em intervalos gigantes, com coordenador e trabalhadores via sockets TCP**

> IFSP Câmpus Jacareí · Programação Paralela e Distribuída · Prof. Lineu Mialaret
> Equipe: Camila Ribeiro, Helena Vieira e Maria Clara Pastor

Este projeto reaproveita a base da 1ª avaliação ([ParalelismoJavaIF](https://github.com/helenavieiranasc/ParalelismoJavaIF)): as bibliotecas OpenHFT Affinity/JNA, o padrão `ExecutorService` + `Callable`/`Future` com fase de redução, o cálculo de speedup/eficiência, a exportação em CSV e os gráficos em Python. Sobre essa base foi acrescentada a camada distribuída (sockets TCP). A Questão 2 usa exatamente a mesma arquitetura da Questão 1: muda só o "núcleo de cálculo" de um intervalo.

---

## 1. Arquitetura

```text
                         ┌──────────────── Coordenador (1 máquina) ────────────────┐
                         │ divide [1, N] em blocos  →  fila de blocos pendentes     │
                         │ 1 thread por trabalhador (servidor concorrente)          │
                         │ soma os parciais (BigInteger) · reenvio · checkpoint     │
                         └───────▲───────────────────▲───────────────────▲──────────┘
             TAREFA id P ini fim │ RESULTADO id valor│                   │   TCP
                         ┌───────┴──────┐    ┌───────┴──────┐    ┌───────┴──────┐
                         │ Trabalhador 1│    │ Trabalhador 2│ …  │ Trabalhador C│
                         │ modo + T thr │    │ modo + T thr │    │ modo + T thr │
                         └──────────────┘    └──────────────┘    └──────────────┘
```

**Protocolo**: texto, uma mensagem por linha. O trabalhador recebe só dois números (início e fim) e devolve um único número, como pede o enunciado.

```text
Trabalhador → Coordenador : OLA <nome> <modo> <threads>
Coordenador → Trabalhador : TAREFA <id> <SOMA_QUADRADOS|PRIMOS> <inicio> <fim>
Trabalhador → Coordenador : RESULTADO <id> <valorParcial> <tempoMs>
Coordenador → Trabalhador : FIM
```

**Balanceamento dinâmico**: os blocos ficam numa fila compartilhada (`ConcurrentLinkedQueue`). Quem termina um bloco pega o próximo, então máquinas mais rápidas processam mais blocos.

**Resiliência** (seção 5):
- Se um trabalhador cair no meio de um bloco, o coordenador detecta a queda da conexão, devolve o bloco à fila e outro trabalhador o processa.
- Com `--checkpoint arquivo.txt`, cada bloco concluído é gravado em disco. Se o próprio coordenador cair, ao reiniciar ele recupera os parciais e processa só os blocos que faltam. O arquivo vale para a mesma combinação de problema, N e tamanho de bloco; ao mudar qualquer um deles, use outro arquivo.

### Modos de cálculo em cada trabalhador

As definições seguem as Aulas 2 e 26: **concorrência** é a organização em tarefas que progridem de forma *intercalada*; **paralelismo** é a execução *fisicamente simultânea* em núcleos diferentes.

| Modo | Implementação | Classificação (Aula 26) |
|---|---|---|
| `SEQUENCIAL` | 1 thread, laço simples | Não concorrente e não paralelo |
| `CONCORRENTE` | T objetos `Thread` dividem o bloco e acumulam num objeto compartilhado protegido por `synchronized`. **Todas as threads são fixadas no mesmo núcleo** (`Affinity.setAffinity(cpuBase)`), então o SO apenas as intercala | Concorrente e não paralelo |
| `PARALELO` | `ExecutorService` (pool fixo de T threads) + `Callable`/`Future`; redução somando os `Future`s; o escalonador do SO escolhe os núcleos | Concorrente e paralelo |
| `PARALELO_AFINIDADE` | Igual ao anterior, mas a tarefa *i* fixa sua thread no núcleo lógico `cpuBase + i` (OpenHFT Affinity, como na Aula 28; ExecutorService, como recomendado na Aula 31 para experimentos com afinidade) | Concorrente e paralelo, com afinidade |
| `FORKJOIN` | `ForkJoinPool` com T threads + `RecursiveTask` no mesmo padrão da `SomaQuadradosTask` da Aula 39: divide o intervalo ao meio até um limiar, faz `fork()` da metade esquerda, `compute()` da direita e `join()`. O balanceamento vem do roubo de trabalho (*work-stealing*) | Concorrente e paralelo (divisão e conquista) |

### Núcleos de cálculo

- **Questão 1** ([SomaQuadrados.java](src/jcrpgpd/q1/SomaQuadrados.java)): **só laço**, sem fórmula. Para N = 10¹³, cada termo chega a 10²⁶ e a soma a ≈ 3,33·10³⁸, muito além de `long` (9,2·10¹⁸). O laço acumula num **inteiro de 128 bits** formado por dois `long`: `Math.multiplyHigh(i,i)` dá a parte alta de i², e o "vai-um" é propagado. Como 2¹²⁸ ≈ 3,40·10³⁸, o intervalo inteiro cabe. A conversão para `BigInteger` acontece uma vez por bloco, e o coordenador soma os parciais em `BigInteger`. A fórmula N(N+1)(2N+1)/6 aparece **apenas para conferir** o resultado.
- **Questão 2** ([ContagemPrimos.java](src/jcrpgpd/q2/ContagemPrimos.java)): **crivo de Eratóstenes segmentado**. Testar cada número por divisão até √n custaria ~10¹⁹ operações para N = 10¹³, o que é inviável. O crivo identifica cada primo do bloco marcando os múltiplos dos primos-base ≤ √fim. Ele usa segmentos de 128 KiB (cabem na cache L2), só ímpares, e os primos-base ficam compartilhados entre as threads, somente para leitura. A conferência usa valores conhecidos de π(N).

---

## 2. Como executar

Pré-requisito: JDK 17+ (testado com JDK 21) e, para os gráficos, Python 3 com `matplotlib`.

```bat
compilar.bat                        :: compila em .\bin
testes.bat                          :: testes de corretude dos núcleos e dos 5 modos
benchmark.bat                       :: bateria completa (1/2/4/8 clientes x 5 modos) + gráficos
```

**Em várias máquinas** (mesma rede):

```bat
:: Máquina do coordenador (ex.: IP 192.168.0.10): problema, N, bloco, nº de trabalhadores
coordenador.bat PRIMOS 1e13 1e10 3

:: Em cada máquina trabalhadora: IP do coordenador, modo, threads
trabalhador.bat 192.168.0.10 PARALELO_AFINIDADE 8
```

Ou direto pela linha de comando:

```bash
java -cp "bin;lib/*" jcrpgpd.distribuido.Coordenador --problema SOMA_QUADRADOS --n 1e13 --bloco 1e10 --clientes 4 --checkpoint ck.txt
java -cp "bin;lib/*" jcrpgpd.distribuido.Trabalhador --host 192.168.0.10 --modo PARALELO --threads 8 --cpu-base 0
```

Modos aceitos em `--modo`: `SEQUENCIAL`, `CONCORRENTE`, `PARALELO`, `PARALELO_AFINIDADE`, `FORKJOIN`.

(No Linux/macOS, troque `;` por `:` no classpath.) O cronômetro do coordenador começa quando todos os `--clientes` esperados se conectam, para não medir a inicialização das JVMs.

---

## 3. Ambiente e metodologia

- **Hardware**: AMD Ryzen 7 5700G, 8 núcleos físicos / 16 lógicos (SMT), Windows 11, JDK 21.0.13 (Temurin).
- **Clientes**: cada trabalhador é um **processo JVM separado**, conectado por TCP ao coordenador (todos na mesma máquina, simulando C máquinas). Com C clientes, cada um usa T = 16 / C threads nos núcleos `[k·T, k·T+T−1]`, para que trabalhadores com afinidade não disputem o mesmo núcleo. O total de threads fica sempre em 16.
- **Medição**: melhor tempo de 2 repetições, com 128 blocos por execução na 1ª bateria e 500 na 2ª.
- **Corretude**: **todas as execuções conferiram** com a referência (coluna `Conferencia = OK` nos CSVs).
- Speedup = T(1 cliente, sequencial) / T. Eficiência = speedup / núcleos usados, contando 1 núcleo por cliente nos modos sequencial e concorrente e C·T nos paralelos.

---

## 4. Resultados

### 4.1 Questão 1: soma dos quadrados, N = 2·10¹⁰

| Clientes | Modo | Thr/cliente | Tempo (s) | Speedup | Eficiência |
|:-:|---|:-:|--:|--:|--:|
| 1 | Sequencial | 1 | 16,67 | 1,00 | 100 % |
| 1 | Concorrente | 16 | 17,46 | 0,95 | 95 % |
| 1 | Paralelo | 16 | 2,34 | **7,12** | 45 % |
| 1 | Paralelo + afinidade | 16 | 3,62 | 4,61 | 29 % |
| 2 | Sequencial | 1 | 8,76 | 1,90 | 95 % |
| 2 | Concorrente | 8 | 9,07 | 1,84 | 92 % |
| 2 | Paralelo | 8 | 2,15 | **7,75** | 48 % |
| 2 | Paralelo + afinidade | 8 | 2,66 | 6,28 | 39 % |
| 4 | Sequencial | 1 | 5,60 | 2,98 | 74 % |
| 4 | Concorrente | 4 | 4,61 | 3,62 | 90 % |
| 4 | Paralelo | 4 | 2,17 | 7,68 | 48 % |
| 4 | Paralelo + afinidade | 4 | 2,38 | 7,02 | 44 % |
| 8 | Sequencial | 1 | 2,86 | 5,82 | 73 % |
| 8 | Concorrente | 2 | 3,19 | 5,23 | 65 % |
| 8 | Paralelo | 2 | 2,33 | 7,15 | 45 % |
| 8 | Paralelo + afinidade | 2 | 2,54 | 6,56 | 41 % |

![Questão 1](resultados/resultados_soma_quadrados.png)

### 4.2 Questão 2: contagem de primos, N = 10¹⁰ (π = 455.052.511)

| Clientes | Modo | Thr/cliente | Tempo (s) | Speedup | Eficiência |
|:-:|---|:-:|--:|--:|--:|
| 1 | Sequencial | 1 | 7,70 | 1,00 | 100 % |
| 1 | Concorrente | 16 | 8,23 | 0,93 | 94 % |
| 1 | Paralelo | 16 | 1,20 | **6,43** | 40 % |
| 1 | Paralelo + afinidade | 16 | 1,99 | 3,88 | 24 % |
| 2 | Sequencial | 1 | 4,48 | 1,72 | 86 % |
| 2 | Concorrente | 8 | 4,10 | 1,88 | 94 % |
| 2 | Paralelo | 8 | 1,16 | 6,63 | 41 % |
| 2 | Paralelo + afinidade | 8 | 1,44 | 5,36 | 34 % |
| 4 | Sequencial | 1 | 2,00 | 3,85 | 96 % |
| 4 | Concorrente | 4 | 2,24 | 3,43 | 86 % |
| 4 | Paralelo | 4 | 1,12 | 6,88 | 43 % |
| 4 | Paralelo + afinidade | 4 | 1,36 | 5,67 | 35 % |
| 8 | Sequencial | 1 | 1,25 | 6,14 | 77 % |
| 8 | Concorrente | 2 | 1,38 | 5,58 | 70 % |
| 8 | Paralelo | 2 | 1,07 | **7,21** | 45 % |
| 8 | Paralelo + afinidade | 2 | 1,32 | 5,84 | 37 % |

![Questão 2](resultados/resultados_primos.png)

### 4.3 Carga maior: só os modos paralelos (N 10× maior)

As execuções paralelas acima duram 1–3 s, curto demais para comparar com segurança "com" e "sem" afinidade. Por isso a comparação foi repetida com 10× mais trabalho.

| Clientes × threads | Soma (N = 2·10¹¹): sem afinidade | com afinidade | Fork/Join | Primos (N = 10¹¹): sem afinidade | com afinidade | Fork/Join |
|:-:|--:|--:|--:|--:|--:|--:|
| 1 × 16 | 23,2 s | 26,2 s (+13 %) | 25,6 s | 15,19 s | 15,24 s (≈) | 13,33 s |
| 2 × 8 | 22,5 s | 23,9 s (+6 %) | 25,2 s | 13,72 s | 13,25 s (−3 %) | 12,83 s |
| 4 × 4 | 24,2 s | 24,6 s (+2 %) | 23,7 s | 12,54 s | 12,46 s (−1 %) | 12,02 s |
| 8 × 2 | 24,6 s | 25,5 s (+3 %) | 24,1 s | 12,07 s | 11,99 s (−1 %) | 13,40 s |

Para a soma, o tempo sequencial estimado é 166,7 s (10 × 16,67 s), o que dá **speedup ≈ 7,2** sem afinidade. π(10¹¹) = 4.118.054.813 conferiu em todas as execuções. A linha "1 × 16" da soma foi medida de novo com a máquina ociosa: a primeira medição (33,9 s com afinidade) coincidiu com outro processo pesado e foi descartada.

![Carga maior soma](resultados/resultados_soma_quadrados_carga_maior.png)
![Carga maior primos](resultados/resultados_primos_carga_maior.png)

### 4.4 Execução com N = 10¹³ (o N do enunciado)

2 trabalhadores × 8 threads, modo `PARALELO`, 1000 blocos de 10¹⁰, checkpoint em disco. Arquivos em `resultados/execucao_1e13_*.txt` e `resultados/checkpoint_*_1e13.txt`.

| Problema | Resultado | Tempo | Blocos por trabalhador | Conferência |
|---|---|--:|:-:|:-:|
| Soma dos quadrados | 333333333333383333333333335000000000000 | 1.212 s (20 min 12 s) | 500 / 500 | OK (fórmula) |
| Contagem de primos | 346065536839 | 2.656 s (44 min 16 s) | 507 / 493 | OK (π(10¹³)) |

- Soma: o tempo sequencial escalado de 2·10¹⁰ (16,67 s × 500) é ≈ 2 h 19 min, o que dá **speedup ≈ 6,9×**. A estimativa feita antes da execução (≈ 19–21 min) se confirmou.
- Primos: a proporção simples (1,20 s × 1000 ≈ 20 min) subestima o tempo. No crivo segmentado, os primos base vão até √N ≈ 3,16 milhões (contra 10⁵ em 10¹⁰), e cada segmento de 128 KiB precisa percorrer todos eles, embora a maioria não marque nenhum número. O custo por número cresceu ≈ 2,2×.
- Nenhum bloco precisou de reenvio. A divisão 507/493 mostra o balanceamento sob demanda: quem termina antes pede o próximo bloco.

---

## 5. Resiliência (demonstrações reais)

**Queda de trabalhador**: 3 trabalhadores, e o `cliente3` foi iniciado com `--falhar-apos 3` (encerra o processo abruptamente ao receber o 3º bloco). Arquivos em `resultados/demo_falha_*.txt`.

```text
[Coordenador] FALHA em cliente3@127.0.0.1 (Connection reset). Bloco 7 [1400000001, 1600000000] devolvido à fila para reenvio.
...
[Coordenador] RESULTADO FINAL = 455052511  (tempo 1.565 ms, reenvios 1)
[Coordenador] Blocos por trabalhador: {cliente1=24, cliente2=24, cliente3=2}
Conferência: OK
```

**Queda do coordenador** (checkpoint): o coordenador foi encerrado à força depois de 4 s, com 38 de 100 blocos gravados. Reiniciado com o mesmo arquivo, ele processou só os 62 restantes e chegou ao valor exato. Arquivos em `resultados/demo_checkpoint_*.txt`.

```text
[Coordenador] Checkpoint 'demo_checkpoint.txt': 38 bloco(s) já concluído(s) foram recuperados.
[Coordenador] ... blocos=100 (pendentes=62) ...
[Coordenador] RESULTADO FINAL = 2666666666866666666670000000000
Conferência: OK
```

---

## 6. Análise e comparações

1. **Concorrente ≈ sequencial (speedup 0,93–0,95 com 1 cliente).** As T threads presas a um núcleo apenas se intercalam, que é a definição de "concorrente e não paralelo" da Aula 26. Não há ganho e há um pequeno custo de trocas de contexto e de sincronização. Com C clientes, o ganho do modo concorrente (1,8×, 3,4–3,6×, 5,2–5,6×) vem **só da distribuição** entre C processos/núcleos, igual ao modo sequencial.

2. **A distribuição escala bem.** Com 1 thread por cliente (modo sequencial), o tempo cai de forma quase proporcional ao número de clientes: 1,7–1,9× com 2, 3,0–3,9× com 4 e 5,8–6,1× com 8. O custo da rede é desprezível, porque cada bloco de ~10⁸ números troca só três números pelo socket. Com 8 clientes a eficiência cai para ~75 %: os 8 processos já ocupam todos os núcleos físicos, e o coordenador, o SO e os coletores de lixo das JVMs disputam os mesmos núcleos.

3. **Paralelismo dentro de cada máquina dá speedup de ~7×.** Com 16 threads, o speedup fica entre 6,4 e 7,7. A eficiência é ~45 % em relação aos 16 núcleos lógicos, mas ~90 % em relação aos **8 núcleos físicos**. Os dois laços são limitados pela unidade de inteiros (ALU), que as duas threads SMT de um mesmo núcleo compartilham, então o SMT acrescenta pouco (Aula 26: "processadores lógicos ≠ núcleos físicos").

4. **Com o total de 16 threads fixo, mudar o número de clientes quase não altera o tempo** (soma: 22,5–24,6 s; primos: 12,1–15,2 s na carga maior). Isso confirma que a arquitetura distribuída tem pouco custo. Nos primos, mais clientes ficaram um pouco melhores (15,2 s → 12,1 s). Uma explicação provável, ainda não verificada: cada processo usa poucas threads com buffers próprios, o que reduz a disputa por cache e memória dentro de cada JVM.

5. **Afinidade: ajuda ou atrapalha conforme o tipo de carga.**
   - **Soma dos quadrados** (carga pura de CPU): fixar threads **piorou**, de forma clara com muitas threads por processo (+13 % com 1×16 e até −35 % de speedup nas execuções curtas) e menos com 8×2 (+3 %). Motivos: (i) com afinidade, o SO não pode tirar uma thread de um núcleo ocupado pelo coordenador, pelo GC/JIT ou por outros processos; (ii) cada bloco só termina quando a sub-tarefa **mais lenta** termina, então um único núcleo atrasado segura todas as outras threads; (iii) no Windows, os núcleos lógicos 2k e 2k+1 são o mesmo núcleo físico, e a fixação por índice não foge desse emparelhamento. Sem afinidade, o escalonador redistribui as threads e compensa esses atrasos.
   - **Contagem de primos** (crivo, mais dependente da memória cache): afinidade **neutra ou levemente melhor** (−1 % a −3 % com 2, 4 e 8 clientes). Manter a thread no mesmo núcleo preserva na L1/L2 o segmento de 128 KiB e o vetor de próximos múltiplos, que era a vantagem esperada da afinidade (Aula 28: isolamento e localidade de cache).
   - **Conclusão**: a afinidade não acelera por si só. Ela compensa quando a localidade de cache importa e quando os núcleos estão reservados para a aplicação. Numa máquina compartilhada, com uma barreira por bloco, o escalonamento livre do SO tende a ser mais robusto. Isso coincide com o observado na 1ª avaliação, em que a afinidade só ajudou em 2 threads.

6. **Fork/Join (RecursiveTask, Aula 39).** Ficou empatado com o ExecutorService: speedup de 7,2–7,8× na soma e 5,5–6,9× nos primos nas execuções curtas. Na carga maior, foi o mais rápido em 5 das 8 configurações (primos com 1, 2 e 4 clientes; soma com 4 e 8). A divisão recursiva com roubo de tarefas equilibra a carga sozinha, sem fixar quantas sub-tarefas cada thread recebe. Na carga maior, a diferença entre Executor, afinidade e Fork/Join ficou abaixo de 15 % em todos os casos.

7. **N = 10¹³ medido** (seção 4.4): soma em 20 min 12 s e primos em 44 min 16 s, ambos exatos. A estimativa original, mantida abaixo para comparação, acertou a soma e subestimou os primos.

   **Estimativa feita antes da execução para N = 10¹³** (extrapolada destas medições, nesta máquina): soma dos quadrados ≈ 2,3 h sequencial e ≈ 19 min com os 16 núcleos; contagem de primos ≈ 25–35 min em paralelo (o crivo cresce um pouco mais que linearmente). Com *M* máquinas iguais, o tempo se divide aproximadamente por *M*. Os blocos de 10¹⁰ sugeridos no enunciado (1000 blocos) mantêm o balanceamento e limitam a perda em caso de falha a um único bloco.

---

## 7. Estrutura

```text
Questoes1e2_Sockets/
├── lib/                          # OpenHFT Affinity, JNA, SLF4J (os mesmos da 1ª avaliação)
├── src/jcrpgpd/
│   ├── comum/   Problema · ModoExecucao · Afinidade
│   ├── q1/      SomaQuadrados          (laço com acumulador de 128 bits)
│   ├── q2/      ContagemPrimos         (crivo de Eratóstenes segmentado)
│   ├── distribuido/
│   │   Coordenador · Trabalhador · MotorCalculo · Protocolo · Conferencia · Argumentos
│   └── benchmark/
│       Benchmark (bateria automática) · TesteLocal (testes de corretude)
├── resultados/                   # CSVs, gráficos, saídas e logs das demonstrações
├── compilar.bat · testes.bat · benchmark.bat · coordenador.bat · trabalhador.bat
└── gerar_graficos.py
```

## Referências

- MIALARET, L. *Notas de Aula de JCRPGPD*, Aulas 2, 26 (concorrência × paralelismo), 28 e 31 (afinidade de CPU, ExecutorService × Fork/Join), 37–39 (sockets e servidor paralelo). IFSP Jacareí, 2026.
- GOETZ, B. et al. *Java Concurrency in Practice*. Addison-Wesley, 2006.
- OpenHFT. *Java-Thread-Affinity* v3.23.3. https://github.com/OpenHFT/Java-Thread-Affinity
- O'NEILL, M. E. The Genuine Sieve of Eratosthenes. *Journal of Functional Programming*, 19(1), 2009.
