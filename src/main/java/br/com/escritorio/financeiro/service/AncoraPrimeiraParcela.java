package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.PrimeiraParcela;
import br.com.escritorio.financeiro.domain.ResponsavelPagamento;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liga o benefício concedido a todos os pagamentos do cliente, sem gravar o vínculo.
 * Entram os lançamentos de qualquer data e de qualquer benefício, inclusive os de outro
 * cadastro da mesma pessoa. A lista destaca o recebimento mais antigo; se nenhum foi
 * recebido, destaca o pagamento mais antigo.
 */
final class AncoraPrimeiraParcela {

    private AncoraPrimeiraParcela() {
    }

    static void distribuir(List<BeneficioConcedido> concessoes, List<PagamentoAgendado> pagamentos) {
        distribuir(concessoes, pagamentos, Map.of());
    }

    /**
     * @param pagamentosDeOutrosCadastros cliente do benefício → outros cadastros da mesma pessoa.
     *                                    Os pagamentos deles entram junto com os do próprio cadastro.
     */
    static void distribuir(List<BeneficioConcedido> concessoes, List<PagamentoAgendado> pagamentos,
                           Map<Long, List<Long>> pagamentosDeOutrosCadastros) {
        Map<Long, List<PagamentoAgendado>> porCliente = new LinkedHashMap<>();
        for (PagamentoAgendado pagamento : pagamentos) {
            porCliente.computeIfAbsent(pagamento.getCliente().getId(), chave -> new ArrayList<>()).add(pagamento);
        }
        for (BeneficioConcedido beneficio : concessoes) {
            List<PagamentoAgendado> doCliente = new ArrayList<>(
                    porCliente.getOrDefault(beneficio.getCliente().getId(), List.of()));
            for (Long outro : pagamentosDeOutrosCadastros.getOrDefault(beneficio.getCliente().getId(), List.of())) {
                doCliente.addAll(porCliente.getOrDefault(outro, List.of()));
            }
            doCliente.sort(Comparator.comparing(PagamentoAgendado::getDataRecebimento)
                    .thenComparing(PagamentoAgendado::getId, Comparator.nullsLast(Long::compareTo)));
            List<PrimeiraParcela> linhas = new ArrayList<>();
            List<Long> responsavelIds = new ArrayList<>();
            List<String> responsavelNomes = new ArrayList<>();
            Set<Long> vistos = new HashSet<>();
            Set<Long> responsaveisVistos = new HashSet<>();
            for (PagamentoAgendado pagamento : doCliente) {
                if (pagamento.getId() != null && !vistos.add(pagamento.getId())) {
                    continue;
                }
                linhas.add(PrimeiraParcela.de(pagamento));
                for (ResponsavelPagamento vinculo : pagamento.getResponsaveis()) {
                    if (vinculo.getResponsavel().getId() != null
                            && responsaveisVistos.add(vinculo.getResponsavel().getId())) {
                        responsavelIds.add(vinculo.getResponsavel().getId());
                        responsavelNomes.add(vinculo.getResponsavel().getNome());
                    }
                }
            }
            beneficio.setPagamentos(linhas);
            beneficio.setResponsaveisDaAgenda(responsavelIds, responsavelNomes);
            beneficio.setPrimeiraParcela(linhas.stream()
                    .filter(PrimeiraParcela::isRecebeu)
                    .findFirst()
                    .orElse(linhas.isEmpty() ? null : linhas.get(0)));
        }
    }
}
