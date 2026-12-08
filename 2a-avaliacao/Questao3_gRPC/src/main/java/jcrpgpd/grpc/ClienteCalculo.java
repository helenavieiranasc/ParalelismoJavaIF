package jcrpgpd.grpc;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.google.common.util.concurrent.ListenableFuture;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;

/**
 * Cliente gRPC demonstrando: chamada unária bloqueante, streaming do servidor, chamadas assíncronas
 * em paralelo (dividindo o intervalo em blocos, como nas questões 1 e 2), deadline e tratamento de erro.
 *
 * Uso: java -cp target/exemplo-grpc.jar jcrpgpd.grpc.ClienteCalculo [host] [porta]
 */
public class ClienteCalculo {

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int porta = args.length > 1 ? Integer.parseInt(args[1]) : 50051;

        // Canal HTTP/2 (reutilizável e thread-safe). usePlaintext = sem TLS, apenas para o exemplo.
        ManagedChannel canal = ManagedChannelBuilder.forAddress(host, porta).usePlaintext().build();
        try {
            // Stub bloqueante: a chamada parece um método local.
            CalculoServiceGrpc.CalculoServiceBlockingStub bloqueante = CalculoServiceGrpc.newBlockingStub(canal);

            System.out.println("1) RPC unário — SomarQuadrados [1, 1.000.000]");
            Resultado r = bloqueante.somarQuadrados(Intervalo.newBuilder().setInicio(1).setFim(1_000_000).build());
            System.out.printf("   soma = %s (%d ms, %s)%n", r.getValor(), r.getTempoMs(), r.getServidor());

            System.out.println("\n2) RPC unário — ContarPrimos [1, 1.000.000]");
            r = bloqueante.contarPrimos(Intervalo.newBuilder().setInicio(1).setFim(1_000_000).build());
            System.out.printf("   primos = %s (%d ms)%n", r.getValor(), r.getTempoMs());

            System.out.println("\n3) Streaming do servidor — ContarPrimosComProgresso [1, 5.000.000]");
            Iterator<Progresso> fluxo = bloqueante.contarPrimosComProgresso(
                    Intervalo.newBuilder().setInicio(1).setFim(5_000_000).build());
            while (fluxo.hasNext()) {
                Progresso p = fluxo.next();
                System.out.printf("   %5.1f%%  até %,d  -> %,d primos%s%n", p.getPercentual(),
                        p.getProcessadoAte(), p.getContagemParcial(), p.getConcluido() ? "  (concluído)" : "");
            }

            System.out.println("\n4) Chamadas assíncronas em paralelo (FutureStub) — [1, 10.000.000] em 8 blocos");
            CalculoServiceGrpc.CalculoServiceFutureStub assincrono = CalculoServiceGrpc.newFutureStub(canal);
            long n = 10_000_000L, blocos = 8, tam = n / blocos;
            long t0 = System.nanoTime();
            List<ListenableFuture<Resultado>> futuros = new ArrayList<>();
            for (int b = 0; b < blocos; b++) {
                long ini = b * tam + 1, fim = (b == blocos - 1) ? n : (b + 1) * tam;
                futuros.add(assincrono.contarPrimos(Intervalo.newBuilder().setInicio(ini).setFim(fim).build()));
            }
            BigInteger total = BigInteger.ZERO;
            for (ListenableFuture<Resultado> f : futuros) total = total.add(new BigInteger(f.get().getValor()));
            System.out.printf("   pi(10^7) = %s (esperado 664579) em %d ms%n", total, (System.nanoTime() - t0) / 1_000_000);

            System.out.println("\n5) Deadline de 50 ms numa chamada longa — [1, 10^9]");
            try {
                bloqueante.withDeadlineAfter(50, TimeUnit.MILLISECONDS)
                        .contarPrimos(Intervalo.newBuilder().setInicio(1).setFim(1_000_000_000L).build());
            } catch (StatusRuntimeException e) {
                System.out.println("   status recebido: " + e.getStatus().getCode());
            }

            System.out.println("\n6) Erro de validação — intervalo [10, 1]");
            try {
                bloqueante.contarPrimos(Intervalo.newBuilder().setInicio(10).setFim(1).build());
            } catch (StatusRuntimeException e) {
                System.out.println("   status recebido: " + e.getStatus().getCode() + " - " + e.getStatus().getDescription());
            }
        } finally {
            canal.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
