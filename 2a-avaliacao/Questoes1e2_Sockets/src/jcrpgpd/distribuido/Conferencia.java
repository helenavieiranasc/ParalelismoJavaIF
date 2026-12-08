package jcrpgpd.distribuido;

import java.math.BigInteger;

import jcrpgpd.comum.Problema;
import jcrpgpd.q1.SomaQuadrados;
import jcrpgpd.q2.ContagemPrimos;

/** Confere o resultado com o valor de referência (fórmula / pi(N) tabelado), quando disponível. */
public final class Conferencia {

    private Conferencia() {
    }

    /** @return valor esperado, ou null se não houver referência para esse N. */
    public static BigInteger esperado(Problema p, long n) {
        if (p == Problema.SOMA_QUADRADOS) return SomaQuadrados.formulaParaConferencia(n);
        long pi = ContagemPrimos.piConhecido(n);
        return pi >= 0 ? BigInteger.valueOf(pi) : null;
    }

    public static String status(Problema p, long n, BigInteger obtido) {
        BigInteger e = esperado(p, n);
        if (e == null) return "SEM_REFERENCIA";
        return e.equals(obtido) ? "OK" : "ERRO(esperado " + e + ")";
    }

    public static void imprimir(Problema p, long n, BigInteger obtido) {
        System.out.println("Conferência: " + status(p, n, obtido));
    }
}
