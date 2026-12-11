package br.com.escritorio.financeiro.dto;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;

/** Situação da primeira parcela do benefício concedido na agenda de pagamentos. */
public enum FiltroPagamentoConcedido {

    TODOS("Todos", true),
    SEM_PAGAMENTO("Sem pagamento", true),
    NA_AGENDA("Na agenda", true),
    RECEBEU("Recebeu", true),
    /** Link antigo: entrou na agenda, agendado ou já recebido. */
    COM_PAGAMENTO("Com pagamento", false);

    private final String rotulo;
    private final boolean visivel;

    FiltroPagamentoConcedido(String rotulo, boolean visivel) {
        this.rotulo = rotulo;
        this.visivel = visivel;
    }

    public String getRotulo() {
        return rotulo;
    }

    /** Some da lista de opções. Continua aceito no endereço, para não quebrar um link já salvo. */
    public boolean isVisivel() {
        return visivel;
    }

    public boolean aceita(BeneficioConcedido beneficio) {
        return switch (this) {
            case TODOS -> true;
            case NA_AGENDA -> beneficio.isNaAgenda();
            case RECEBEU -> beneficio.isRecebeu();
            case SEM_PAGAMENTO -> !beneficio.isComPagamento();
            case COM_PAGAMENTO -> beneficio.isComPagamento();
        };
    }
}
