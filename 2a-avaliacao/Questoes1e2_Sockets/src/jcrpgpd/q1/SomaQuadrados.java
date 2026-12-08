package jcrpgpd.q1;

import java.math.BigInteger;

/**
 * Questão 1 — Soma dos quadrados em um intervalo, usando SOMENTE laço de repetição.
 *
 * Problema de tamanho: para N = 10^13, cada termo i^2 chega a 10^26 (> Long.MAX_VALUE ≈ 9,2·10^18)
 * e a soma total chega a ≈ 3,33·10^38. Usar BigInteger dentro do laço seria muito lento, então
 * o laço acumula em um inteiro de 128 bits sem sinal representado por dois long (alto, baixo):
 *
 *   i^2 (128 bits) = Math.multiplyHigh(i, i) : (i * i)
 *   soma += i^2  -> soma dos 64 bits baixos com propagação do "vai-um" para os 64 bits altos.
 *
 * 2^128 ≈ 3,40·10^38, portanto até o intervalo inteiro [1, 10^13] cabe num único acumulador.
 * A conversão para BigInteger acontece apenas uma vez, no final do bloco.
 */
public final class SomaQuadrados {

    private SomaQuadrados() {
    }

    /** Soma i^2 para i em [inicio, fim] (intervalo fechado). */
    public static BigInteger somar(long inicio, long fim) {
        long alto = 0L;
        long baixo = 0L;
        for (long i = inicio; i <= fim; i++) {
            long qBaixo = i * i;                    // 64 bits baixos de i^2
            long qAlto = Math.multiplyHigh(i, i);   // 64 bits altos de i^2 (i > 0)
            long novoBaixo = baixo + qBaixo;
            // vai-um: houve estouro (sem sinal) na soma dos 64 bits baixos?
            long vaiUm = Long.compareUnsigned(novoBaixo, baixo) < 0 ? 1L : 0L;
            alto += qAlto + vaiUm;
            baixo = novoBaixo;
        }
        return paraBigInteger(alto, baixo);
    }

    static BigInteger paraBigInteger(long alto, long baixo) {
        BigInteger a = new BigInteger(Long.toUnsignedString(alto));
        BigInteger b = new BigInteger(Long.toUnsignedString(baixo));
        return a.shiftLeft(64).add(b);
    }

    /**
     * Fórmula fechada N(N+1)(2N+1)/6 — usada EXCLUSIVAMENTE para conferir o resultado
     * nos testes/benchmark, nunca para calcular.
     */
    public static BigInteger formulaParaConferencia(long n) {
        BigInteger bn = BigInteger.valueOf(n);
        return bn.multiply(bn.add(BigInteger.ONE))
                 .multiply(bn.shiftLeft(1).add(BigInteger.ONE))
                 .divide(BigInteger.valueOf(6));
    }
}
