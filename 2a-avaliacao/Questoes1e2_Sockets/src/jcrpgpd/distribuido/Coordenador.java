package jcrpgpd.distribuido;

import java.io.BufferedReader;
import java.io.EOFException;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.math.BigInteger;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jcrpgpd.comum.Problema;

/**
 * Coordenador (1 máquina): divide [1, N] em blocos, distribui os blocos aos trabalhadores conectados
 * via sockets TCP e soma os resultados parciais.
 *
 * - Servidor concorrente: uma thread por trabalhador conectado (pool "cached").
 * - Balanceamento dinâmico: fila compartilhada de blocos; quem termina primeiro pega o próximo.
 * - Resiliência: se a conexão com um trabalhador cair no meio de um bloco, o bloco volta para a fila
 *   e é reenviado para outro trabalhador; os blocos já concluídos não são perdidos.
 * - Checkpoint opcional em disco: cada bloco concluído é gravado; se o próprio coordenador cair,
 *   ao reiniciar com o mesmo arquivo ele retoma apenas os blocos que faltam.
 *
 * Uso: java jcrpgpd.distribuido.Coordenador --problema SOMA_QUADRADOS|PRIMOS --n 1e13 --bloco 1e10
 *                                            [--porta 5050] [--clientes 4] [--checkpoint arq.txt]
 */
public final class Coordenador {

    /** Configuração de uma execução. */
    public static final class Config {
        public Problema problema = Problema.SOMA_QUADRADOS;
        public long n = 10_000_000_000L;
        public long bloco = 100_000_000L;
        public int porta = Protocolo.PORTA_PADRAO;
        /** Quantidade de trabalhadores aguardada antes de iniciar (e de começar a cronometrar). */
        public int clientesEsperados = 1;
        public String arquivoCheckpoint = null;
        public boolean verboso = true;
    }

    /** Resultado de uma execução. */
    public static final class Resultado {
        public BigInteger total;
        public long tempoMs;
        public int blocos;
        public int reenvios;
        public Map<String, Integer> blocosPorTrabalhador;
    }

    private static final class Bloco {
        final int id;
        final long inicio;
        final long fim;

        Bloco(int id, long inicio, long fim) {
            this.id = id;
            this.inicio = inicio;
            this.fim = fim;
        }
    }

    private final Config cfg;
    private final ConcurrentLinkedQueue<Bloco> pendentes = new ConcurrentLinkedQueue<>();
    private final Map<String, Integer> blocosPorTrabalhador = new ConcurrentHashMap<>();
    private final AtomicInteger reenvios = new AtomicInteger();
    private final AtomicInteger seqTrabalhador = new AtomicInteger();
    private CountDownLatch restantes;
    private CountDownLatch conectados;
    private BigInteger total = BigInteger.ZERO;
    private PrintWriter checkpoint;
    private int totalBlocos;

    public Coordenador(Config cfg) {
        this.cfg = cfg;
    }

    public Resultado executar() throws Exception {
        Set<Long> concluidos = carregarCheckpoint();
        int id = 0;
        for (long a = 1; a <= cfg.n; a += cfg.bloco) {
            long b = Math.min(cfg.n, a + cfg.bloco - 1);
            if (!concluidos.contains(a)) pendentes.add(new Bloco(id, a, b));
            id++;
            if (b == cfg.n) break;   // evita estouro de a + bloco perto de Long.MAX_VALUE
        }
        totalBlocos = id;
        restantes = new CountDownLatch(pendentes.size());
        conectados = new CountDownLatch(Math.max(1, cfg.clientesEsperados));

        log("Coordenador: problema=%s N=%,d bloco=%,d blocos=%d (pendentes=%d) porta=%d aguardando %d trabalhador(es)",
                cfg.problema, cfg.n, cfg.bloco, totalBlocos, pendentes.size(), cfg.porta, cfg.clientesEsperados);

        ExecutorService atendentes = Executors.newCachedThreadPool();
        try (ServerSocket servidor = new ServerSocket(cfg.porta)) {
            Thread aceitador = new Thread(() -> aceitar(servidor, atendentes), "aceitador");
            aceitador.setDaemon(true);
            aceitador.start();

            conectados.await();
            long t0 = System.nanoTime();
            log("Todos os trabalhadores conectados. Distribuindo blocos...");
            restantes.await();
            long t1 = System.nanoTime();

            Resultado r = new Resultado();
            synchronized (this) {
                r.total = total;
            }
            r.tempoMs = Math.max(1, (t1 - t0) / 1_000_000);
            r.blocos = totalBlocos;
            r.reenvios = reenvios.get();
            r.blocosPorTrabalhador = new java.util.TreeMap<>(blocosPorTrabalhador);

            atendentes.shutdown();
            atendentes.awaitTermination(5, TimeUnit.SECONDS);
            log("RESULTADO FINAL = %s  (tempo %,d ms, reenvios %d)", r.total, r.tempoMs, r.reenvios);
            log("Blocos por trabalhador: %s", r.blocosPorTrabalhador);
            return r;
        } finally {
            atendentes.shutdownNow();
            if (checkpoint != null) checkpoint.close();
        }
    }

    private void aceitar(ServerSocket servidor, ExecutorService atendentes) {
        while (!servidor.isClosed()) {
            try {
                Socket s = servidor.accept();
                atendentes.submit(() -> atender(s));
            } catch (SocketException fechado) {
                return;
            } catch (Exception e) {
                if (!servidor.isClosed()) System.err.println("Erro no accept: " + e);
            } catch (Throwable t) {
                return;   // pool encerrado
            }
        }
    }

    /** Conversa com um trabalhador (executa numa thread dedicada). */
    private void atender(Socket socket) {
        String nome = "trabalhador-" + seqTrabalhador.incrementAndGet();
        Bloco emAndamento = null;
        try (Socket s = socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)) {
            s.setTcpNoDelay(true);

            String ola = in.readLine();
            if (ola == null || !ola.startsWith(Protocolo.OLA)) return;
            String[] p = ola.split(" ");
            if (p.length > 1) nome = p[1] + "@" + s.getInetAddress().getHostAddress();
            log("Conectou: %s (modo=%s, threads=%s)", nome, p.length > 2 ? p[2] : "?", p.length > 3 ? p[3] : "?");
            conectados.countDown();
            conectados.await();

            while (true) {
                if (restantes.getCount() == 0) {
                    out.println(Protocolo.FIM);
                    return;
                }
                emAndamento = pendentes.poll();
                if (emAndamento == null) {
                    // nada na fila agora, mas pode haver bloco em andamento que volte por falha
                    restantes.await(50, TimeUnit.MILLISECONDS);
                    continue;
                }
                out.println(Protocolo.TAREFA + " " + emAndamento.id + " " + cfg.problema + " "
                        + emAndamento.inicio + " " + emAndamento.fim);
                String resp = in.readLine();
                if (resp == null) throw new EOFException("conexão encerrada");
                String[] r = resp.split(" ");
                if (!Protocolo.RESULTADO.equals(r[0]) || Integer.parseInt(r[1]) != emAndamento.id)
                    throw new IOException("resposta inesperada: " + resp);
                registrar(emAndamento, new BigInteger(r[2]), nome);
                emAndamento = null;
            }
        } catch (Exception e) {
            if (emAndamento != null) {
                pendentes.add(emAndamento);    // REENVIO: o bloco volta para a fila
                reenvios.incrementAndGet();
                log("FALHA em %s (%s). Bloco %d [%d, %d] devolvido à fila para reenvio.",
                        nome, e.getMessage(), emAndamento.id, emAndamento.inicio, emAndamento.fim);
            } else if (restantes.getCount() > 0) {
                log("Trabalhador %s desconectou (%s).", nome, e.getMessage());
            }
        }
    }

    private void registrar(Bloco b, BigInteger parcial, String nome) {
        synchronized (this) {
            total = total.add(parcial);
            if (checkpoint != null) {
                checkpoint.println(b.inicio + ";" + b.fim + ";" + parcial);
                checkpoint.flush();
            }
        }
        blocosPorTrabalhador.merge(nome, 1, Integer::sum);
        restantes.countDown();
        long feitos = totalBlocos - restantes.getCount();
        long passo = Math.max(1, totalBlocos / 10);
        if (cfg.verboso && (feitos % passo == 0 || restantes.getCount() == 0))
            log("Progresso: %d/%d blocos", feitos, totalBlocos);
    }

    private Set<Long> carregarCheckpoint() throws IOException {
        Set<Long> concluidos = new HashSet<>();
        if (cfg.arquivoCheckpoint == null) return concluidos;
        File f = new File(cfg.arquivoCheckpoint);
        if (f.exists()) {
            for (String linha : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String[] p = linha.trim().split(";");
                if (p.length != 3) continue;
                concluidos.add(Long.parseLong(p[0]));
                total = total.add(new BigInteger(p[2]));
            }
            log("Checkpoint '%s': %d bloco(s) já concluído(s) foram recuperados.", f.getName(), concluidos.size());
        }
        checkpoint = new PrintWriter(new FileWriter(f, StandardCharsets.UTF_8, true));
        return concluidos;
    }

    private void log(String fmt, Object... args) {
        if (cfg.verboso) System.out.println("[Coordenador] " + String.format(fmt, args));
    }

    public static void main(String[] args) throws Exception {
        Argumentos a = new Argumentos(args);
        Config c = new Config();
        c.problema = Problema.valueOf(a.texto("problema", "SOMA_QUADRADOS").toUpperCase());
        c.n = a.longo("n", 10_000_000_000L);
        c.bloco = a.longo("bloco", Math.max(1, c.n / 100));
        c.porta = a.inteiro("porta", Protocolo.PORTA_PADRAO);
        c.clientesEsperados = a.inteiro("clientes", 1);
        c.arquivoCheckpoint = a.texto("checkpoint", null);
        Resultado r = new Coordenador(c).executar();
        Conferencia.imprimir(c.problema, c.n, r.total);
    }
}
