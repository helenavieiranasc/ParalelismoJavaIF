package jcrpgpd.comum;

/**
 * Como cada trabalhador calcula o bloco recebido do coordenador.
 */
public enum ModoExecucao {

    /** Linha de base: 1 thread, sem divisão do bloco. */
    SEQUENCIAL,

    /**
     * Concorrente: o bloco é dividido entre T threads (java.lang.Thread) que acumulam o resultado
     * numa variável compartilhada protegida por exclusão mútua (synchronized). Todas as threads
     * são fixadas no MESMO núcleo, de modo que elas se intercalam no tempo (concorrência),
     * mas nunca executam ao mesmo tempo (sem paralelismo real).
     */
    CONCORRENTE,

    /**
     * Paralelo sem afinidade: ExecutorService + Callable/Future com T threads; o escalonador
     * do sistema operacional decide em quais núcleos cada thread roda (e pode migrá-las).
     */
    PARALELO,

    /**
     * Paralelo com afinidade: igual ao anterior, mas cada thread é fixada em um núcleo lógico
     * distinto via OpenHFT Affinity (SetThreadAffinityMask no Windows / sched_setaffinity no Linux).
     */
    PARALELO_AFINIDADE,

    /**
     * Paralelo com Fork/Join (Aulas 30, 31 e 39): RecursiveTask que divide o intervalo ao meio
     * recursivamente até um limiar; as sub-tarefas são executadas por um ForkJoinPool com
     * roubo de trabalho (work-stealing), sem afinidade.
     */
    FORKJOIN
}
