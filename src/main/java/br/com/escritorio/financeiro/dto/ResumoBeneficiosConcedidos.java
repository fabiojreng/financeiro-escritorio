package br.com.escritorio.financeiro.dto;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;

import java.util.List;

/**
 * Benefícios do mês já com a primeira parcela marcada. As contagens ignoram o filtro de
 * pagamento, para o título mostrar os três estados da busca inteira.
 */
public record ResumoBeneficiosConcedidos(List<BeneficioConcedido> beneficios,
                                        int semPagamento, int naAgenda, int recebeu) {
}
