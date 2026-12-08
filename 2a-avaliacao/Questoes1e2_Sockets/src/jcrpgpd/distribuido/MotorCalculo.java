package jcrpgpd.distribuido;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.RecursiveTask;

import jcrpgpd.comum.Afinidade;
import jcrpgpd.comum.ModoExecucao;
import jcrpgpd.comum.Problema;

/**
 * Executa, dentro de UM trabalhador, o cálculo de um bloco [inicio, fim] recebido do coordenador,
 * segundo o modo escolhido (sequencial, concorrente, paralelo, paralelo com afinidade).
 */
public final class MotorCalculo implements AutoCloseable {

    private final ModoExecucao modo;
    private final int threads;
    private final int cpuBase;
    private final ExecutorService pool;

    /**
     * @param threads quantidade de threads por bloco (ignorado no modo SEQUENCIAL)
     * @param cpuBase primeiro núcleo lógico usado por este trabalhador (para afinidade); permite que
     *                vários trabalhadores na mesma máquina usem núcleos disjuntos
     */
    public MotorCalculo(ModoExecucao modo, int threads, int cpuBase) {
        this.modo = modo;
        this.threads = (modo == ModoExecucao.SEQUENCIAL) ? 1 : Math.max(1, threads);
        this.cpuBase = cpuBase;
        boolean usaPool = modo == ModoExecucao.PARALELO || modo == ModoExecucao.PARALELO_AFINIDADE;
        this.pool = usaPool ? Executors.newFixedThreadPool(this.threads) : null;
        this.forkJoin = (modo == ModoExecucao.FORKJOIN) ? new ForkJoinPool(this.threads) : null;
    }

    private final ForkJoinPool forkJoin;

    public int getThreads() {
        return threads;
    }

    public BigInteger calcular(Problema problema, long inicio, long fim) throws Exception {
        switch (modo) {
            case SEQUENCIAL:
                return problema.calcular(inicio, fim);
            case CONCORRENTE:
                return concorrente(problema, inicio, fim);
            case PARALELO:
                return paralelo(problema, inicio, fim, false);
            case PARALELO_AFINIDADE:
                return paralelo(problema, inicio, fim, true);
            case FORKJOIN:
                return forkJoin.invoke(new TarefaIntervalo(problema, inicio, fim, limiarForkJoin(inicio, fim)));
            default:
                throw new IllegalStateException("Modo desconhecido: " + modo);
        }
    }

    // ------------------------------------------------------------------ concorrente

    /** Acumulador compartilhado entre as threads concorrentes (seção crítica). */
    private static final class Acumulador {
        private BigInteger total = BigInteger.ZERO;

        synchronized void somar(BigInteger parcial) {
            total = total.add(parcial);
        }

        synchronized BigInteger valor() {
            return total;
        }
    }

    /**
     * Concorrência: T threads criadas explicitamente, TODAS presas ao mesmo núcleo ({@code cpuBase}).
     * O SO alterna entre elas (time-slicing); o tempo total tende a ser igual ou pior que o sequencial,
     * evidenciando que concorrência ≠ paralelismo. O resultado parcial de cada thread entra no
     * acumulador compartilhado por meio de um bloco synchronized (exclusão mútua).
     */
    private BigInteger concorrente(Problema problema, long inicio, long fim) throws InterruptedException {
        long[][] partes = dividir(inicio, fim, threads);
        Acumulador acumulador = new Acumulador();
        List<Thread> lista = new ArrayList<>();
        Throwable[] erro = new Throwable[1];

        for (long[] parte : partes) {
            Thread t = new Thread(() -> {
                try {
                    Afinidade.fixarThreadAtual(cpuBase);          // mesmo núcleo para todas
                    acumulador.somar(problema.calcular(parte[0], parte[1]));
                } catch (Throwable ex) {
                    synchronized (erro) { erro[0] = ex; }
                }
            }, "concorrente-" + parte[0]);
            lista.add(t);
            t.start();
        }
        for (Thread t : lista) t.join();
        if (erro[0] != null) throw new RuntimeException(erro[0]);
        return acumulador.valor();
    }

    // ------------------------------------------------------------------ paralelo

    /**
     * Paralelismo de dados (mesmo padrão da 1ª avaliação): o bloco é dividido em T sub-intervalos,
     * cada um vira um Callable submetido ao ExecutorService; a fase de redução soma os Futures.
     * Com afinidade, a tarefa i fixa sua thread no núcleo (cpuBase + i).
     */
    private BigInteger paralelo(Problema problema, long inicio, long fim, boolean afinidade) throws Exception {
        long[][] partes = dividir(inicio, fim, threads);
        List<Future<BigInteger>> futuros = new ArrayList<>(partes.length);
        for (int i = 0; i < partes.length; i++) {
            final long a = partes[i][0];
            final long b = partes[i][1];
            final int cpu = cpuBase + i;
            futuros.add(pool.submit(() -> {
                if (afinidade) Afinidade.fixarThreadAtual(cpu);
                return problema.calcular(a, b);
            }));
        }
        BigInteger total = BigInteger.ZERO;
        for (Future<BigInteger> f : futuros) total = total.add(f.get());   // redução
        return total;
    }

    // ------------------------------------------------------------------ fork/join

    /**
     * Mesmo padrão da SomaQuadradosTask da Aula 39: se o intervalo é pequeno (<= limiar) calcula
     * direto; senão divide ao meio, faz fork() da metade esquerda, compute() da direita e join().
     */
    static final class TarefaIntervalo extends RecursiveTask<BigInteger> {
        private final Problema problema;
        private final long inicio;
        private final long fim;
        private final long limiar;

        TarefaIntervalo(Problema problema, long inicio, long fim, long limiar) {
            this.problema = problema;
            this.inicio = inicio;
            this.fim = fim;
            this.limiar = limiar;
        }

        @Override
        protected BigInteger compute() {
            if (fim - inicio + 1 <= limiar) return problema.calcular(inicio, fim);
            long meio = inicio + (fim - inicio) / 2;
            TarefaIntervalo esquerda = new TarefaIntervalo(problema, inicio, meio, limiar);
            TarefaIntervalo direita = new TarefaIntervalo(problema, meio + 1, fim, limiar);
            esquerda.fork();
            BigInteger resultadoDireita = direita.compute();
            return esquerda.join().add(resultadoDireita);
        }
    }

    /**
     * Limiar: ~8 folhas por thread (bom balanceamento via work-stealing) e no mínimo 10^6 números
     * por folha, para diluir o custo fixo de preparar o crivo (primos-base) em cada folha.
     */
    private long limiarForkJoin(long inicio, long fim) {
        long tamanho = fim - inicio + 1;
        return Math.max(1_000_000L, tamanho / (threads * 8L));
    }

    /** Divide [inicio, fim] em até {@code partes} sub-intervalos contíguos de tamanho ~igual. */
    static long[][] dividir(long inicio, long fim, int partes) {
        long tamanho = fim - inicio + 1;
        int p = (int) Math.max(1, Math.min(partes, tamanho));
        long base = tamanho / p;
        long resto = tamanho % p;
        long[][] r = new long[p][2];
        long a = inicio;
        for (int i = 0; i < p; i++) {
            long len = base + (i < resto ? 1 : 0);
            r[i][0] = a;
            r[i][1] = a + len - 1;
            a += len;
        }
        return r;
    }

    @Override
    public void close() {
        if (pool != null) pool.shutdownNow();
        if (forkJoin != null) forkJoin.shutdownNow();
    }
}
