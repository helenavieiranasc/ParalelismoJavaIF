package jcrpgpd.distribuido;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.math.BigInteger;
import java.net.ConnectException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import jcrpgpd.comum.Afinidade;
import jcrpgpd.comum.ModoExecucao;
import jcrpgpd.comum.Problema;

/**
 * Trabalhador (uma ou várias máquinas): conecta ao coordenador via socket TCP, recebe blocos
 * [inicio, fim], calcula o resultado parcial (no modo escolhido) e devolve apenas esse número.
 *
 * Uso: java jcrpgpd.distribuido.Trabalhador --host 192.168.0.10 [--porta 5050]
 *          --modo SEQUENCIAL|CONCORRENTE|PARALELO|PARALELO_AFINIDADE [--threads 8] [--cpu-base 0]
 *          [--nome maquinaA] [--falhar-apos K]
 *
 * --falhar-apos K simula uma queda: ao receber a K-ésima tarefa o processo termina abruptamente
 * sem responder, para demonstrar o reenvio do bloco pelo coordenador.
 */
public final class Trabalhador {

    public static void main(String[] args) throws Exception {
        Argumentos a = new Argumentos(args);
        String host = a.texto("host", "localhost");
        int porta = a.inteiro("porta", Protocolo.PORTA_PADRAO);
        ModoExecucao modo = ModoExecucao.valueOf(a.texto("modo", "PARALELO").toUpperCase());
        int threads = a.inteiro("threads", Afinidade.nucleosLogicos());
        int cpuBase = a.inteiro("cpu-base", 0);
        String nome = a.texto("nome", "w" + ProcessHandle.current().pid());
        int falharApos = a.inteiro("falhar-apos", -1);
        boolean silencioso = a.tem("silencioso");

        try (MotorCalculo motor = new MotorCalculo(modo, threads, cpuBase);
             Socket s = conectar(host, porta);
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true)) {
            s.setTcpNoDelay(true);
            out.println(Protocolo.OLA + " " + nome + " " + modo + " " + motor.getThreads());
            if (!silencioso)
                System.out.printf("[%s] conectado a %s:%d (modo=%s, threads=%d, cpu-base=%d)%n",
                        nome, host, porta, modo, motor.getThreads(), cpuBase);

            int recebidas = 0;
            String linha;
            while ((linha = in.readLine()) != null) {
                if (linha.equals(Protocolo.FIM)) break;
                String[] p = linha.split(" ");          // TAREFA id PROBLEMA inicio fim
                int id = Integer.parseInt(p[1]);
                Problema problema = Problema.valueOf(p[2]);
                long inicio = Long.parseLong(p[3]);
                long fim = Long.parseLong(p[4]);

                if (++recebidas == falharApos) {
                    System.out.printf("[%s] SIMULANDO QUEDA durante o bloco %d [%d, %d]!%n", nome, id, inicio, fim);
                    Runtime.getRuntime().halt(1);
                }

                long t0 = System.nanoTime();
                BigInteger parcial = motor.calcular(problema, inicio, fim);
                long ms = (System.nanoTime() - t0) / 1_000_000;
                out.println(Protocolo.RESULTADO + " " + id + " " + parcial + " " + ms);
                if (!silencioso)
                    System.out.printf("[%s] bloco %d [%d, %d] -> %s (%d ms)%n", nome, id, inicio, fim, parcial, ms);
            }
            if (!silencioso) System.out.printf("[%s] fim (%d blocos processados)%n", nome, recebidas);
        } catch (java.net.SocketException e) {
            System.err.printf("[%s] conexão com o coordenador perdida (%s). Encerrando.%n", nome, e.getMessage());
        }
    }

    /** Tenta conectar por até ~30 s (o coordenador pode ainda estar subindo). */
    private static Socket conectar(String host, int porta) throws Exception {
        for (int tentativa = 0; ; tentativa++) {
            try {
                return new Socket(host, porta);
            } catch (ConnectException e) {
                if (tentativa >= 300) throw e;
                Thread.sleep(100);
            }
        }
    }
}
