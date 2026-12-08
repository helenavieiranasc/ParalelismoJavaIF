# 2ª Avaliação de JCRPGPD: Programação Paralela e Distribuída

IFSP Câmpus Jacareí · Prof. Lineu Mialaret · 2º semestre de 2026
Equipe: Camila Ribeiro, Helena Vieira e Maria Clara Pastor

| Questão | Pasta | Conteúdo |
|---|---|---|
| 1ª: Soma dos quadrados (sockets TCP) | [Questoes1e2_Sockets](Questoes1e2_Sockets/README.md) | Coordenador + trabalhadores; modos sequencial, concorrente, paralelo com e sem afinidade (e Fork/Join); 1/2/4/8 clientes; gráficos e análise |
| 2ª: Contagem de primos (sockets TCP) | [Questoes1e2_Sockets](Questoes1e2_Sockets/README.md) | Mesma arquitetura da 1ª, com crivo de Eratóstenes segmentado |
| 3ª: Pesquisa sobre gRPC + exemplo em Java | [Questao3_gRPC](Questao3_gRPC/README.md) | [Texto de pesquisa](Questao3_gRPC/PESQUISA_gRPC.md) e projeto Maven com servidor e cliente gRPC |

## Outros arquivos

| Arquivo | Conteúdo |
|---|---|
| [apresentacao.bat](apresentacao.bat) | Menu usado para rodar as três questões na apresentação (Windows) |
| [slides/](slides/Apresentacao-2a-Avaliacao.pdf) | Slides apresentados pela equipe |

## Reaproveitamento da 1ª avaliação

Da [1ª avaliação](../README.md) vieram as bibliotecas OpenHFT Affinity/JNA, o padrão `ExecutorService` + `Callable`/`Future` com fase de redução, o cálculo de speedup/eficiência, a exportação em CSV e os gráficos em Python.
