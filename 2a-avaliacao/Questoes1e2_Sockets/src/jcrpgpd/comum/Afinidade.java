package jcrpgpd.comum;

/**
 * Encapsula a fixação de threads em núcleos (CPU affinity) usando a biblioteca OpenHFT Affinity,
 * a mesma utilizada na 1ª avaliação. Se a biblioteca nativa não estiver disponível, o programa
 * continua funcionando, apenas sem afinidade (e avisa uma única vez).
 */
public final class Afinidade {

    static {
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "error");
    }

    private static volatile boolean disponivel = true;
    private static volatile boolean avisado = false;

    private Afinidade() {
    }

    public static int nucleosLogicos() {
        return Runtime.getRuntime().availableProcessors();
    }

    /** Fixa a thread atual no núcleo lógico {@code cpu} (módulo o número de núcleos). */
    public static boolean fixarThreadAtual(int cpu) {
        if (!disponivel) return false;
        int alvo = Math.floorMod(cpu, nucleosLogicos());
        try {
            net.openhft.affinity.Affinity.setAffinity(alvo);
            return true;
        } catch (Throwable t) {
            disponivel = false;
            if (!avisado) {
                avisado = true;
                System.err.println("[Afinidade] indisponível neste sistema (" + t + "). Seguindo sem afinidade.");
            }
            return false;
        }
    }

    /** Devolve a máscara de afinidade atual da thread (para diagnóstico). */
    public static String mascaraAtual() {
        try {
            return net.openhft.affinity.Affinity.getAffinity().toString();
        } catch (Throwable t) {
            return "indisponível";
        }
    }

    /** Teste rápido: fixa a thread atual no núcleo 1 e lê a máscara de volta. */
    public static void main(String[] args) {
        System.out.println("Núcleos lógicos: " + nucleosLogicos());
        System.out.println("Máscara inicial : " + mascaraAtual());
        fixarThreadAtual(1);
        System.out.println("Após fixar em 1 : " + mascaraAtual());
    }
}
