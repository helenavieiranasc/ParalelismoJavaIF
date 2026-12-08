package jcrpgpd.grpc;

import java.math.BigInteger;
import java.util.concurrent.TimeUnit;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;

/**
 * Servidor gRPC: implementa o serviço definido em calculo.proto.
 *
 * Uso: java -cp target/exemplo-grpc.jar jcrpgpd.grpc.ServidorCalculo [porta]
 */
public class ServidorCalculo {

    /** Implementação do serviço: estende a classe base gerada pelo protoc. */
    static class CalculoServiceImpl extends CalculoServiceGrpc.CalculoServiceImplBase {

        private final String nome;

        CalculoServiceImpl(String nome) {
            this.nome = nome;
        }

        @Override
        public void somarQuadrados(Intervalo req, StreamObserver<Resultado> resposta) {
            if (!valido(req, resposta)) return;
            long t0 = System.nanoTime();
            BigInteger soma = BigInteger.ZERO;
            long acumulado = 0;                          // acumula em long e "despeja" antes de estourar
            for (long i = req.getInicio(); i <= req.getFim(); i++) {
                long q = i * i;
                if (i > 3_037_000_499L || acumulado > Long.MAX_VALUE - q) {
                    soma = soma.add(BigInteger.valueOf(acumulado));
                    acumulado = 0;
                    if (i > 3_037_000_499L) {            // i^2 não cabe em long
                        soma = soma.add(BigInteger.valueOf(i).multiply(BigInteger.valueOf(i)));
                        continue;
                    }
                }
                acumulado += q;
            }
            soma = soma.add(BigInteger.valueOf(acumulado));
            resposta.onNext(Resultado.newBuilder()
                    .setValor(soma.toString())
                    .setTempoMs((System.nanoTime() - t0) / 1_000_000)
                    .setServidor(nome)
                    .build());
            resposta.onCompleted();
        }

        @Override
        public void contarPrimos(Intervalo req, StreamObserver<Resultado> resposta) {
            if (!valido(req, resposta)) return;
            long t0 = System.nanoTime();
            long contagem = 0;
            io.grpc.Context ctx = io.grpc.Context.current();
            for (long i = req.getInicio(); i <= req.getFim(); i++) {
                if (ehPrimo(i)) contagem++;
                // cliente desistiu (deadline estourado ou cancelamento): para de trabalhar
                if ((i & 0xFFFF) == 0 && ctx.isCancelled()) {
                    System.out.println("Chamada cancelada pelo cliente em i=" + i + "; interrompendo.");
                    return;
                }
            }
            resposta.onNext(Resultado.newBuilder()
                    .setValor(Long.toString(contagem))
                    .setTempoMs((System.nanoTime() - t0) / 1_000_000)
                    .setServidor(nome)
                    .build());
            resposta.onCompleted();
        }

        @Override
        public void contarPrimosComProgresso(Intervalo req, StreamObserver<Progresso> resposta) {
            if (!valido(req, resposta)) return;
            long inicio = req.getInicio(), fim = req.getFim();
            long total = fim - inicio + 1;
            long passo = Math.max(1, total / 10);        // envia ~10 atualizações
            long contagem = 0;
            for (long i = inicio; i <= fim; i++) {
                if (ehPrimo(i)) contagem++;
                boolean ultimo = (i == fim);
                if ((i - inicio + 1) % passo == 0 || ultimo) {
                    resposta.onNext(Progresso.newBuilder()
                            .setProcessadoAte(i)
                            .setContagemParcial(contagem)
                            .setPercentual(100.0 * (i - inicio + 1) / total)
                            .setConcluido(ultimo)
                            .build());
                }
            }
            resposta.onCompleted();
        }

        private static boolean valido(Intervalo req, StreamObserver<?> resposta) {
            if (req.getInicio() < 1 || req.getFim() < req.getInicio()) {
                resposta.onError(Status.INVALID_ARGUMENT
                        .withDescription("intervalo inválido: [" + req.getInicio() + ", " + req.getFim() + "]")
                        .asRuntimeException());
                return false;
            }
            return true;
        }

        static boolean ehPrimo(long n) {
            if (n < 2) return false;
            if (n % 2 == 0) return n == 2;
            if (n % 3 == 0) return n == 3;
            for (long d = 5; d * d <= n; d += 6)       // 6k ± 1
                if (n % d == 0 || n % (d + 2) == 0) return false;
            return true;
        }
    }

    public static void main(String[] args) throws Exception {
        int porta = args.length > 0 ? Integer.parseInt(args[0]) : 50051;
        Server servidor = ServerBuilder.forPort(porta)
                .addService(new CalculoServiceImpl("servidor:" + porta))
                .build()
                .start();
        System.out.println("Servidor gRPC ouvindo na porta " + porta);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("Encerrando servidor gRPC...");
            try {
                servidor.shutdown().awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }));
        servidor.awaitTermination();
    }
}
