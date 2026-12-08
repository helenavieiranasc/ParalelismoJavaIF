package jcrpgpd.distribuido;

import java.util.HashMap;
import java.util.Map;

/** Leitor mínimo de argumentos no formato --chave valor. */
public final class Argumentos {

    private final Map<String, String> valores = new HashMap<>();

    public Argumentos(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String chave = args[i].substring(2);
                String valor = (i + 1 < args.length && !args[i + 1].startsWith("--")) ? args[++i] : "true";
                valores.put(chave, valor);
            }
        }
    }

    public String texto(String chave, String padrao) {
        return valores.getOrDefault(chave, padrao);
    }

    public int inteiro(String chave, int padrao) {
        return valores.containsKey(chave) ? Integer.parseInt(valores.get(chave)) : padrao;
    }

    /** Aceita notação 1e13, 10^13 ou 10000000000000. */
    public long longo(String chave, long padrao) {
        return valores.containsKey(chave) ? parseLongo(valores.get(chave)) : padrao;
    }

    public boolean tem(String chave) {
        return valores.containsKey(chave);
    }

    public static long parseLongo(String s) {
        s = s.trim().replace("_", "");
        if (s.contains("^")) {
            String[] p = s.split("\\^");
            long r = 1, b = Long.parseLong(p[0]);
            for (int i = 0; i < Integer.parseInt(p[1]); i++) r = Math.multiplyExact(r, b);
            return r;
        }
        if (s.toLowerCase().contains("e")) {
            String[] p = s.toLowerCase().split("e");
            long r = Long.parseLong(p[0]);
            for (int i = 0; i < Integer.parseInt(p[1]); i++) r = Math.multiplyExact(r, 10L);
            return r;
        }
        return Long.parseLong(s);
    }
}
