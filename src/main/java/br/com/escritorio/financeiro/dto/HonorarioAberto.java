package br.com.escritorio.financeiro.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Honorários raiz que um pagamento da agenda pode continuar: em aberto ou, se não houver nenhum,
 * já quitados (Recebido) do mesmo cliente e benefício.
 */
public record HonorarioAberto(Long id, String dataRecebimento, String dataFormatada, String tipoServico,
                              BigDecimal original, BigDecimal recebido, BigDecimal saldo, boolean negociado,
                              boolean quitado) {

    public record Lista(List<HonorarioAberto> origens) {
    }
}
