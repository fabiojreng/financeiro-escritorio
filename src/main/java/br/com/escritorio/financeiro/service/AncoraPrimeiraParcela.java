package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.PrimeiraParcela;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Liga cada benefício concedido à primeira parcela da agenda, sem gravar o vínculo.
 * A parcela é o pagamento mais antigo do mesmo cliente e do mesmo benefício, com data no mês
 * da concessão ou depois. A concessão mais antiga fica com o pagamento mais antigo ainda livre.
 */
final class AncoraPrimeiraParcela {

    private AncoraPrimeiraParcela() {
    }

    static void distribuir(List<BeneficioConcedido> concessoes, List<PagamentoAgendado> pagamentos) {
        Map<Par, List<BeneficioConcedido>> beneficiosPorPar = new LinkedHashMap<>();
        for (BeneficioConcedido beneficio : concessoes) {
            beneficiosPorPar.computeIfAbsent(par(beneficio), chave -> new ArrayList<>()).add(beneficio);
        }
        Map<Par, List<PagamentoAgendado>> pagamentosPorPar = new LinkedHashMap<>();
        for (PagamentoAgendado pagamento : pagamentos) {
            pagamentosPorPar.computeIfAbsent(par(pagamento), chave -> new ArrayList<>()).add(pagamento);
        }
        for (Map.Entry<Par, List<BeneficioConcedido>> entrada : beneficiosPorPar.entrySet()) {
            List<BeneficioConcedido> beneficios = entrada.getValue();
            beneficios.sort(Comparator.comparing(BeneficioConcedido::getCompetencia)
                    .thenComparing(BeneficioConcedido::getId, Comparator.nullsLast(Long::compareTo)));
            List<PagamentoAgendado> fila = new ArrayList<>(
                    pagamentosPorPar.getOrDefault(entrada.getKey(), List.of()));
            fila.sort(Comparator.comparing(PagamentoAgendado::getDataRecebimento)
                    .thenComparing(PagamentoAgendado::getId, Comparator.nullsLast(Long::compareTo)));
            int indice = 0;
            for (BeneficioConcedido beneficio : beneficios) {
                while (indice < fila.size()
                        && fila.get(indice).getDataRecebimento().isBefore(beneficio.getCompetencia())) {
                    indice++;
                }
                if (indice < fila.size()) {
                    beneficio.setPrimeiraParcela(PrimeiraParcela.de(fila.get(indice)));
                    indice++;
                } else {
                    beneficio.setPrimeiraParcela(null);
                }
            }
        }
    }

    private static Par par(BeneficioConcedido beneficio) {
        return new Par(beneficio.getCliente().getId(), beneficio.getTipoServico().getId());
    }

    private static Par par(PagamentoAgendado pagamento) {
        return new Par(pagamento.getCliente().getId(), pagamento.getTipoServico().getId());
    }

    private record Par(Long clienteId, Long tipoServicoId) {
    }
}
