package jcrpgpd.benchmark;

import java.math.BigInteger;

import jcrpgpd.comum.ModoExecucao;
import jcrpgpd.comum.Problema;
import jcrpgpd.distribuido.MotorCalculo;
import jcrpgpd.q1.SomaQuadrados;
import jcrpgpd.q2.ContagemPrimos;

/** Testes de corretude dos núcleos de cálculo e medição de vazão (sem rede). */
public final class TesteLocal {

    static int falhas = 0;

    static void checar(String nome, Object esperado, Object obtido) {
        boolean ok = esperado.equals(obtido);
        if (!ok) falhas++;
        System.out.printf("%-55s %s%n", nome, ok ? "OK" : "FALHOU (esperado " + esperado + ", obtido " + obtido + ")");
    }

    static boolean primoPorDivisao(long x) {
        if (x < 2) return false;
        if (x % 2 == 0) return x == 2;
        for (long d = 3; d * d <= x; d += 2) if (x % d == 0) return false;
        return true;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== Corretude ==");
        for (long n : new long[]{1, 2, 10, 1000, 3_037_000_500L / 1000}) {
            checar("Soma quadrados [1," + n + "]", SomaQuadrados.formulaParaConferencia(n), SomaQuadrados.somar(1, n));
        }
        // trecho perto de 10^13 (termos com mais de 64 bits): soma de blocos = diferença das fórmulas
        long a = 9_999_999_000_000L, b = 10_000_000_000_000L;
        BigInteger esperado = SomaQuadrados.formulaParaConferencia(b).subtract(SomaQuadrados.formulaParaConferencia(a - 1));
        checar("Soma quadrados [10^13-10^6, 10^13] (128 bits)", esperado, SomaQuadrados.somar(a, b));

        for (long n : new long[]{10, 100, 1000, 1_000_000, 100_000_000}) {
            checar("pi(" + n + ")", ContagemPrimos.piConhecido(n), ContagemPrimos.contar(1, n));
        }
        // decomposição em blocos arbitrários deve dar o mesmo total
        long soma = 0;
        for (long x = 1; x <= 1_000_000; x += 77_777) soma += ContagemPrimos.contar(x, Math.min(1_000_000, x + 77_776));
        checar("pi(10^6) somando blocos de 77.777", 78_498L, soma);
        checar("primos em [2,2]", 1L, ContagemPrimos.contar(2, 2));
        checar("primos em [1,1]", 0L, ContagemPrimos.contar(1, 1));
        long x0 = 1_000_000_000_000L, x1 = x0 + 2_000;
        long porDivisao = 0;
        for (long x = x0; x <= x1; x++) if (primoPorDivisao(x)) porDivisao++;
        checar("primos em [10^12, 10^12+2000] (vs. divisão por tentativa)", porDivisao, ContagemPrimos.contar(x0, x1));

        for (ModoExecucao m : ModoExecucao.values()) {
            try (MotorCalculo motor = new MotorCalculo(m, 8, 0)) {
                checar("Motor " + m + " primos [10^9, 10^9+5*10^7]",
                        BigInteger.valueOf(ContagemPrimos.contar(1_000_000_000L, 1_050_000_000L)),
                        motor.calcular(Problema.PRIMOS, 1_000_000_000L, 1_050_000_000L));
                checar("Motor " + m + " primos [1,10^7]", BigInteger.valueOf(664_579L), motor.calcular(Problema.PRIMOS, 1, 10_000_000));
                checar("Motor " + m + " quadrados [1,10^7]", SomaQuadrados.formulaParaConferencia(10_000_000),
                        motor.calcular(Problema.SOMA_QUADRADOS, 1, 10_000_000));
            }
        }

        System.out.println("\n== Vazão (1 thread) ==");
        for (int r = 0; r < 2; r++) {
            long n = 2_000_000_000L;
            long t0 = System.nanoTime();
            SomaQuadrados.somar(1, n);
            double s = (System.nanoTime() - t0) / 1e9;
            System.out.printf("Soma quadrados: %,d números em %.2f s (%.2f ns/número)%n", n, s, s * 1e9 / n);
            long base = 1_000_000_000_000L;
            t0 = System.nanoTime();
            ContagemPrimos.contar(base, base + n);
            s = (System.nanoTime() - t0) / 1e9;
            System.out.printf("Primos perto de 10^12: %,d números em %.2f s (%.2f ns/número)%n", n, s, s * 1e9 / n);
        }
        System.out.println(falhas == 0 ? "\nTODOS OS TESTES PASSARAM" : "\n" + falhas + " FALHA(S)");
        if (falhas > 0) System.exit(1);
    }
}
