package br.com.escritorio.financeiro.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Dois cadastros da mesma pessoa quando um nome só acrescenta sobrenome ao outro. */
final class NomesParecidos {

    /** Abaixo disto, "Ana Beatriz Silva" casaria com outra Ana Beatriz Silva. */
    private static final int PALAVRAS_MINIMAS = 4;
    private static final Pattern SEPARADOR = Pattern.compile("[\\s\\-–—]+");

    private NomesParecidos() {
    }

    /**
     * Verdadeiro quando um nome é o outro com palavras a mais no fim, e o mais curto já tem nome e
     * sobrenomes suficientes para não juntar pessoas diferentes.
     */
    /** Mesmo nome, ou um nome só acrescenta sobrenome ao outro. */
    static boolean mesmaPessoa(String a, String b) {
        if (comparavel(a).equals(comparavel(b))) {
            return true;
        }
        return umCompletaOOutro(a, b);
    }

    static boolean umCompletaOOutro(String a, String b) {
        String menor = comparavel(a);
        String maior = comparavel(b);
        if (menor.equals(maior)) {
            return false;
        }
        if (maior.length() < menor.length()) {
            String troca = menor;
            menor = maior;
            maior = troca;
        }
        if (menor.split(" ").length < PALAVRAS_MINIMAS) {
            return false;
        }
        return maior.startsWith(menor + " ");
    }

    /** "Salário-maternidade" e "Salario maternidade" são o mesmo benefício. */
    static String chaveBeneficio(String nome) {
        return SEPARADOR.matcher(comparavel(nome)).replaceAll(" ").trim();
    }

    private static String comparavel(String nome) {
        String limpo = nome == null ? "" : nome.trim().replaceAll("\\s+", " ");
        String semAcento = Normalizer.normalize(limpo, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toLowerCase(Locale.ROOT);
    }
}
