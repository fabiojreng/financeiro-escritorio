package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.PrimeiraParcela;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liga cada benefício concedido à primeira parcela da agenda, sem gravar o vínculo.
 * A parcela é o pagamento mais antigo do mesmo cliente e do mesmo benefício, no mês da
 * concessão ou em qualquer mês depois. A concessão mais antiga fica com esse pagamento;
 * a seguinte usa o próximo que sobrar.
 */
final class AncoraPrimeiraParcela {

    private AncoraPrimeiraParcela() {
    }

    static void distribuir(List<BeneficioConcedido> concessoes, List<PagamentoAgendado> pagamentos) {
        distribuir(concessoes, pagamentos, Map.of());
    }

    /**
     * @param pagamentoNoOutroCliente cliente do benefício → outro cadastro da mesma pessoa, cujo nome
     *                                só completa o deste. Os pagamentos dele entram quando o próprio
     *                                cadastro do benefício não tem parcela.
     */
    static void distribuir(List<BeneficioConcedido> concessoes, List<PagamentoAgendado> pagamentos,
                           Map<Long, Long> pagamentoNoOutroCliente) {
        Set<Long> usados = new HashSet<>();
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
                    usados.add(fila.get(indice).getId());
                    indice++;
                } else {
                    beneficio.setPrimeiraParcela(null);
                }
            }
        }
        completarComOOutroCadastro(concessoes, pagamentos, pagamentoNoOutroCliente, usados);
    }

    private static void completarComOOutroCadastro(List<BeneficioConcedido> concessoes,
                                                   List<PagamentoAgendado> pagamentos,
                                                   Map<Long, Long> pagamentoNoOutroCliente,
                                                   Set<Long> usados) {
        List<BeneficioConcedido> semParcela = concessoes.stream()
                .filter(beneficio -> beneficio.getPrimeiraParcela() == null)
                .sorted(Comparator.comparing(BeneficioConcedido::getCompetencia)
                        .thenComparing(BeneficioConcedido::getId, Comparator.nullsLast(Long::compareTo)))
                .toList();
        for (BeneficioConcedido beneficio : semParcela) {
            Long outro = pagamentoNoOutroCliente.get(beneficio.getCliente().getId());
            if (outro == null) {
                continue;
            }
            pagamentos.stream()
                    .filter(pagamento -> outro.equals(pagamento.getCliente().getId()))
                    .filter(pagamento -> mesmoBeneficio(pagamento, beneficio))
                    .filter(pagamento -> !pagamento.getDataRecebimento().isBefore(beneficio.getCompetencia()))
                    .filter(pagamento -> pagamento.getId() == null || !usados.contains(pagamento.getId()))
                    .min(Comparator.comparing(PagamentoAgendado::getDataRecebimento)
                            .thenComparing(PagamentoAgendado::getId, Comparator.nullsLast(Long::compareTo)))
                    .ifPresent(pagamento -> {
                        beneficio.setPrimeiraParcela(PrimeiraParcela.de(pagamento));
                        usados.add(pagamento.getId());
                    });
        }
    }

    private static Par par(BeneficioConcedido beneficio) {
        return new Par(beneficio.getCliente().getId(), NomesParecidos.chaveBeneficio(beneficio.getTipoServico().getNome()));
    }

    private static Par par(PagamentoAgendado pagamento) {
        return new Par(pagamento.getCliente().getId(), NomesParecidos.chaveBeneficio(pagamento.getTipoServico().getNome()));
    }

    private static boolean mesmoBeneficio(PagamentoAgendado pagamento, BeneficioConcedido beneficio) {
        return NomesParecidos.chaveBeneficio(pagamento.getTipoServico().getNome())
                .equals(NomesParecidos.chaveBeneficio(beneficio.getTipoServico().getNome()));
    }

    private record Par(Long clienteId, String beneficio) {
    }
}
