package br.com.escritorio.financeiro.dto;

import br.com.escritorio.financeiro.domain.CalculoHonorarios;
import br.com.escritorio.financeiro.domain.NegociacaoHonorario;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Original, negociado, recebido e saldo de um honorário, com ou sem acordo.
 * {@code totalDevido} é o valor do honorário (o negociado, quando há acordo).
 * {@code pagoNeste} é só o que entrou naquele pagamento, sem somar os outros créditos do mesmo honorário.
 */
public record ValoresHonorario(BigDecimal original, BigDecimal negociado, BigDecimal desconto, BigDecimal recebido,
                               BigDecimal saldo, int quantidadeParcelas, boolean temNegociacao,
                               boolean continuacao, Long origemId, LocalDate dataOrigem, BigDecimal saldoAcordo,
                               boolean origemNegociada, BigDecimal totalDevido, BigDecimal pagoNeste) {

    public static ValoresHonorario de(PagamentoAgendado pagamento, NegociacaoHonorario negociacao,
                                      BigDecimal recebido, int quantidadeParcelas) {
        return de(pagamento, negociacao, recebido, quantidadeParcelas, false);
    }

    public static ValoresHonorario de(PagamentoAgendado pagamento, NegociacaoHonorario negociacao,
                                      BigDecimal recebido, int quantidadeParcelas, boolean temContinuacoes) {
        BigDecimal pago = recebido == null ? BigDecimal.ZERO : recebido;
        BigDecimal neste = CalculoHonorarios.pagoNaOrigem(pagamento, temContinuacoes);
        if (negociacao != null) {
            BigDecimal saldo = CalculoHonorarios.saldo(negociacao.getValorNegociado(), pago);
            return new ValoresHonorario(negociacao.getValorOriginal(), negociacao.getValorNegociado(),
                    negociacao.getDesconto(), pago, saldo, quantidadeParcelas, true, false, null, null, saldo, false,
                    negociacao.getValorNegociado(), neste);
        }
        BigDecimal original = pagamento.getValorHonorario();
        if (original == null) {
            return vazio();
        }
        BigDecimal saldo = CalculoHonorarios.saldo(original, pago);
        return new ValoresHonorario(original, original, BigDecimal.ZERO, pago, saldo, 0, false, false, null, null,
                saldo, false, original, neste);
    }

    /**
     * Pagamento que continua o honorário de outro: a dívida fica na origem, aqui só entra o que a
     * cliente pagou ao escritório com este crédito. O total e o saldo são os do acordo inteiro.
     */
    public static ValoresHonorario fatia(PagamentoAgendado pagamento, PagamentoAgendado origem,
                                         ValoresHonorario acordo) {
        BigDecimal neste = CalculoHonorarios.pagoNaContinuacao(pagamento);
        return new ValoresHonorario(null, null, BigDecimal.ZERO, neste,
                null, 0, acordo.temNegociacao(), true, origem.getId(), origem.getDataRecebimento(),
                acordo.faltaQuitar(), acordo.temNegociacao(), acordo.totalDevido(), neste);
    }

    public static ValoresHonorario vazio() {
        return new ValoresHonorario(null, null, BigDecimal.ZERO, BigDecimal.ZERO, null, 0, false, false, null, null,
                null, false, null, BigDecimal.ZERO);
    }

    /** Quanto ainda falta para quitar o honorário, depois de tudo o que já foi pago. */
    public BigDecimal faltaQuitar() {
        return continuacao ? saldoAcordo : saldo;
    }
}
