package jcrpgpd.benchmark;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jcrpgpd.comum.Afinidade;
import jcrpgpd.comum.ModoExecucao;
import jcrpgpd.comum.Problema;
import jcrpgpd.distribuido.Argumentos;
import jcrpgpd.distribuido.Conferencia;
import jcrpgpd.distribuido.Coordenador;

/**
 * Executa automaticamente a bateria de experimentos: para cada quantidade de clientes e cada modo,
 * sobe um coordenador e lança C processos JVM trabalhadores (cada processo = uma "máquina"),
 * mede o tempo e grava speedup/eficiência em CSV.
 *
 * Divisão de núcleos: com C clientes numa máquina de L núcleos lógicos, cada trabalhador usa
 * T = L / C threads e os núcleos [k*T, k*T + T - 1] (trabalhador k), para que trabalhadores
 * diferentes não disputem os mesmos núcleos quando há afinidade.
 *
 * Uso: java jcrpgpd.benchmark.Benchmark --problema PRIMOS --n 1e10 --bloco 1e8
 *          [--clientes 1,2,4,8] [--modos SEQUENCIAL,CONCORRENTE,PARALELO,PARALELO_AFINIDADE]
 *          [--repeticoes 1] [--csv resultados_primos.csv]
 */
public final class Benchmark {

    static final class Linha {
        Problema problema;
        long n;
        int clientes;
        ModoExecucao modo;
        int threadsPorCliente;
        int nucleosUsados;
        long tempoMs;
        double speedup;
        double eficiencia;
        String conferencia;
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.US);
        Argumentos a = new Argumentos(args);
        Problema problema = Problema.valueOf(a.texto("problema", "SOMA_QUADRADOS").toUpperCase());
        long n = a.longo("n", 10_000_000_000L);
        long bloco = a.longo("bloco", Math.max(1, n / 128));
        int repeticoes = a.inteiro("repeticoes", 1);
        String csv = a.texto("csv", "resultados_" + problema.name().toLowerCase() + ".csv");
        int porta = a.inteiro("porta", 5050);
        int nucleos = Afinidade.nucleosLogicos();

        List<Integer> clientes = new ArrayList<>();
        for (String s : a.texto("clientes", "1,2,4,8").split(",")) clientes.add(Integer.parseInt(s.trim()));
        List<ModoExecucao> modos = new ArrayList<>();
        for (String s : a.texto("modos", "SEQUENCIAL,CONCORRENTE,PARALELO,PARALELO_AFINIDADE,FORKJOIN").split(","))
            modos.add(ModoExecucao.valueOf(s.trim().toUpperCase()));

        System.out.printf("==== BENCHMARK %s | N=%,d | bloco=%,d | núcleos lógicos=%d ====%n",
                problema, n, bloco, nucleos);

        List<Linha> linhas = new ArrayList<>();
        for (int c : clientes) {
            for (ModoExecucao modo : modos) {
                int t = (modo == ModoExecucao.SEQUENCIAL) ? 1 : Math.max(1, nucleos / c);
                long melhor = Long.MAX_VALUE;
                BigInteger total = null;
                for (int r = 0; r < repeticoes; r++) {
                    Coordenador.Resultado res = rodar(problema, n, bloco, porta, c, modo, t);
                    melhor = Math.min(melhor, res.tempoMs);
                    total = res.total;
                }
                Linha l = new Linha();
                l.problema = problema;
                l.n = n;
                l.clientes = c;
                l.modo = modo;
                l.threadsPorCliente = t;
                // núcleos efetivamente disponíveis ao cálculo: no concorrente cada cliente usa 1 núcleo
                l.nucleosUsados = (modo == ModoExecucao.SEQUENCIAL || modo == ModoExecucao.CONCORRENTE) ? c : c * t;
                l.tempoMs = melhor;
                l.conferencia = Conferencia.status(problema, n, total);
                linhas.add(l);
                System.out.printf("  clientes=%d  modo=%-18s  threads/cliente=%-2d  tempo=%,8d ms  [%s]%n",
                        c, modo, t, melhor, l.conferencia);
            }
        }

        // linha de base: 1 cliente sequencial (ou o primeiro experimento, se ele não foi executado)
        long base = linhas.get(0).tempoMs;
        for (Linha l : linhas)
            if (l.clientes == 1 && l.modo == ModoExecucao.SEQUENCIAL) base = l.tempoMs;
        // permite informar uma linha de base medida/estimada à parte (ex.: bateria só com modos paralelos)
        if (a.tem("base-ms")) base = a.longo("base-ms", base);
        for (Linha l : linhas) {
            l.speedup = (double) base / l.tempoMs;
            l.eficiencia = l.speedup / l.nucleosUsados * 100.0;
        }

        imprimirTabela(linhas, base);
        salvarCsv(linhas, csv);
        System.out.println("CSV salvo em " + new File(csv).getAbsolutePath());
    }

    static Coordenador.Resultado rodar(Problema problema, long n, long bloco, int porta, int clientes,
                                       ModoExecucao modo, int threads) throws Exception {
        Coordenador.Config cfg = new Coordenador.Config();
        cfg.problema = problema;
        cfg.n = n;
        cfg.bloco = bloco;
        cfg.porta = porta;
        cfg.clientesEsperados = clientes;
        cfg.verboso = false;

        String javaBin = ProcessHandle.current().info().command().orElse("java");
        String cp = System.getProperty("java.class.path");
        List<Process> processos = new ArrayList<>();
        File logErros = new File("trabalhadores_erros.log");
        for (int k = 0; k < clientes; k++) {
            List<String> cmd = List.of(javaBin, "-cp", cp,
                    "-Dorg.slf4j.simpleLogger.defaultLogLevel=error",
                    "jcrpgpd.distribuido.Trabalhador",
                    "--host", "localhost", "--porta", String.valueOf(porta),
                    "--modo", modo.name(), "--threads", String.valueOf(threads),
                    "--cpu-base", String.valueOf(k * threads), "--nome", "cliente" + (k + 1),
                    "--silencioso");
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.appendTo(logErros));
            processos.add(pb.start());
        }
        try {
            return new Coordenador(cfg).executar();
        } finally {
            for (Process p : processos) {
                if (!p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly();
            }
        }
    }

    static void imprimirTabela(List<Linha> linhas, long base) {
        String sep = "-".repeat(104);
        System.out.println();
        System.out.println(sep);
        System.out.printf("%-9s %-20s %-10s %-8s %-12s %-9s %-11s %-15s%n",
                "Clientes", "Modo", "Thr/cli", "Núcleos", "Tempo (ms)", "Speedup", "Eficiência", "Conferência");
        System.out.println(sep);
        for (Linha l : linhas)
            System.out.printf("%-9d %-20s %-10d %-8d %-12d %-9.2f %-10.1f%% %-15s%n",
                    l.clientes, l.modo, l.threadsPorCliente, l.nucleosUsados, l.tempoMs,
                    l.speedup, l.eficiencia, l.conferencia);
        System.out.println(sep);
        System.out.printf("Linha de base (1 cliente, sequencial): %,d ms%n", base);
    }

    static void salvarCsv(List<Linha> linhas, String arquivo) throws Exception {
        try (PrintWriter pw = new PrintWriter(new FileWriter(arquivo, StandardCharsets.UTF_8))) {
            pw.println("Problema,N,Clientes,Modo,ThreadsPorCliente,NucleosUsados,TempoMs,Speedup,Eficiencia,Conferencia");
            for (Linha l : linhas)
                pw.printf(Locale.US, "%s,%d,%d,%s,%d,%d,%d,%.3f,%.1f,%s%n",
                        l.problema, l.n, l.clientes, l.modo, l.threadsPorCliente, l.nucleosUsados,
                        l.tempoMs, l.speedup, l.eficiencia, l.conferencia);
        }
    }
}
