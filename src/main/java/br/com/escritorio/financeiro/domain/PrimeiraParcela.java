package br.com.escritorio.financeiro.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Primeira parcela da agenda de um benefício concedido. Calculada na consulta, não é gravada. */
public record PrimeiraParcela(Long pagamentoId, LocalDate data, StatusPagamento status,
                              BigDecimal valor, String banco) {

    public boolean isRecebeu() {
        return status == StatusPagamento.RECEBIDO;
    }

    public static PrimeiraParcela de(PagamentoAgendado pagamento) {
        return new PrimeiraParcela(pagamento.getId(), pagamento.getDataRecebimento(), pagamento.getStatus(),
                pagamento.getValor(), pagamento.getBanco());
    }
}
