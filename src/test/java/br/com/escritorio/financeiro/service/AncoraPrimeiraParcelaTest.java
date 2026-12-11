package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.Cliente;
import br.com.escritorio.financeiro.domain.EntidadeBase;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.PrimeiraParcela;
import br.com.escritorio.financeiro.domain.Responsavel;
import br.com.escritorio.financeiro.domain.StatusPagamento;
import br.com.escritorio.financeiro.domain.TipoServico;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AncoraPrimeiraParcelaTest {

    private final YearMonth novembro = YearMonth.of(2026, 11);
    private final Cliente maria = cliente(10L);
    private final TipoServico maternidade = tipo(1L, "Salário-maternidade");
    private final TipoServico bpc = tipo(2L, "BPC/LOAS");

    @Test
    void pagamentoAnteriorAoMesTambemConta() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado anterior = pagamento(5L, maria, maternidade, novembro.minusMonths(1).atEndOfMonth(),
                StatusPagamento.RECEBIDO);
        PagamentoAgendado noDia = pagamento(6L, maria, maternidade, novembro.atDay(1), StatusPagamento.AGENDADO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(anterior, noDia));

        assertThat(beneficio.isRecebeu()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(anterior.getId());
    }

    @Test
    void aParcelaMaisAntigaDecideEOStatusSeguinteNaoMudaAMarca() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado primeira = pagamento(5L, maria, maternidade, novembro.atDay(10), StatusPagamento.RECEBIDO);
        PagamentoAgendado seguinte = pagamento(6L, maria, maternidade, novembro.atDay(20), StatusPagamento.AGENDADO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(seguinte, primeira));

        assertThat(beneficio.isRecebeu()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(primeira.getId());
        assertThat(beneficio.getPrimeiraParcela().data()).isEqualTo(novembro.atDay(10));
    }

    @Test
    void pagamentoDeNovembroFicaNaConcessaoDeNovembroMesmoComOutraMaisAntiga() {
        BeneficioConcedido outubro = concessao(1L, maria, maternidade, novembro.minusMonths(1));
        BeneficioConcedido deNovembro = concessao(2L, maria, maternidade, novembro);
        PagamentoAgendado emOutubro = pagamento(4L, maria, maternidade, novembro.minusMonths(1).atDay(15),
                StatusPagamento.RECEBIDO);
        PagamentoAgendado emNovembro = pagamento(5L, maria, maternidade, novembro.atDay(24), StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(deNovembro, outubro), List.of(emNovembro, emOutubro));

        assertThat(outubro.getPagamentos()).extracting(PrimeiraParcela::pagamentoId)
                .containsExactly(emOutubro.getId(), emNovembro.getId());
        assertThat(deNovembro.getPagamentos()).extracting(PrimeiraParcela::pagamentoId)
                .containsExactly(emOutubro.getId(), emNovembro.getId());
        assertThat(deNovembro.getPrimeiraParcela().pagamentoId()).isEqualTo(emOutubro.getId());
    }

    @Test
    void pagamentoMesesDepoisEntraNaAgendaDaConcessao() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado emJaneiro = pagamento(5L, maria, maternidade, novembro.plusMonths(2).atDay(10),
                StatusPagamento.AGENDADO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(emJaneiro));

        assertThat(beneficio.isNaAgenda()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(emJaneiro.getId());
        assertThat(beneficio.getPrimeiraParcela().data()).isEqualTo(novembro.plusMonths(2).atDay(10));
    }

    @Test
    void concessaoAntigaUsaOPagamentoPosteriorEOMesSeguinteFicaComOProximo() {
        BeneficioConcedido outubro = concessao(1L, maria, maternidade, novembro.minusMonths(1));
        BeneficioConcedido deNovembro = concessao(2L, maria, maternidade, novembro);
        PagamentoAgendado emNovembro = pagamento(5L, maria, maternidade, novembro.atDay(24), StatusPagamento.AGENDADO);
        PagamentoAgendado emJaneiro = pagamento(6L, maria, maternidade, novembro.plusMonths(2).atDay(8),
                StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(deNovembro, outubro), List.of(emJaneiro, emNovembro));

        assertThat(outubro.getPagamentos()).extracting(PrimeiraParcela::pagamentoId)
                .containsExactly(emNovembro.getId(), emJaneiro.getId());
        assertThat(deNovembro.getPagamentos()).extracting(PrimeiraParcela::pagamentoId)
                .containsExactly(emNovembro.getId(), emJaneiro.getId());
        assertThat(deNovembro.isRecebeu()).isTrue();
        assertThat(deNovembro.getPrimeiraParcela().pagamentoId()).isEqualTo(emJaneiro.getId());
    }

    @Test
    void tipoEscritoDeOutroJeitoContaComoOMesmoBeneficio() {
        TipoServico comAcento = tipo(1L, "Salário-maternidade");
        TipoServico semAcento = tipo(9L, "Salario-maternidade");
        BeneficioConcedido beneficio = concessao(1L, maria, comAcento, novembro);
        PagamentoAgendado pagamento = pagamento(5L, maria, semAcento, novembro.atDay(24), StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(pagamento));

        assertThat(beneficio.isRecebeu()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(pagamento.getId());
    }

    @Test
    void pagamentoNoCadastroCujoNomeOOutroSoCompleta() {
        Cliente curto = cliente(10L, "Alana Gabriella Lima Ferreira");
        Cliente longo = cliente(11L, "Alana Gabriella Lima Ferreira Santana");
        BeneficioConcedido beneficio = concessao(1L, longo, maternidade, novembro);
        PagamentoAgendado pagamento = pagamento(5L, curto, maternidade, novembro.atDay(12), StatusPagamento.AGENDADO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(pagamento),
                Map.of(longo.getId(), List.of(curto.getId())));

        assertThat(beneficio.isNaAgenda()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(pagamento.getId());
    }

    @Test
    void nomesQueNaoSeCompletamNaoSaoAMesmaPessoa() {
        assertThat(NomesParecidos.umCompletaOOutro(
                "Alana Gabriella Lima Ferreira", "Alana Gabriella Lima Ferreira Santana")).isTrue();
        assertThat(NomesParecidos.umCompletaOOutro(
                "Ana Beatriz Silva Lima", "Ana Beatriz Silva da Conceição")).isFalse();
        assertThat(NomesParecidos.umCompletaOOutro("Ana Beatriz Silva", "Ana Beatriz Silva Lima")).isFalse();
    }

    @Test
    void responsavelDoPagamentoApareceQuandoOBeneficioNaoTem() {
        Responsavel jeane = new Responsavel("Jeane Oliveira", null);
        id(jeane, 7L);
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado pagamento = pagamento(5L, maria, maternidade, novembro.atDay(10), StatusPagamento.AGENDADO);
        pagamento.adicionarResponsavel(jeane);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(pagamento));

        assertThat(beneficio.getResponsavel()).isNull();
        assertThat(beneficio.getResponsavelExibido()).isEqualTo("Jeane Oliveira");
        assertThat(beneficio.temResponsavel(7L)).isTrue();
    }

    @Test
    void pagamentoDeOutroBeneficioDoMesmoClienteTambemEntra() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado outro = pagamento(5L, maria, bpc, novembro.atDay(10), StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(outro));

        assertThat(beneficio.isRecebeu()).isTrue();
        assertThat(beneficio.getPagamentos()).hasSize(1);
        assertThat(beneficio.getPrimeiraParcela().beneficio()).isEqualTo("BPC/LOAS");
    }

    private BeneficioConcedido concessao(long id, Cliente cliente, TipoServico tipo, YearMonth mes) {
        BeneficioConcedido beneficio = new BeneficioConcedido(cliente, tipo, null, mes);
        id(beneficio, id);
        return beneficio;
    }

    private PagamentoAgendado pagamento(long id, Cliente cliente, TipoServico tipo, LocalDate data,
                                        StatusPagamento status) {
        PagamentoAgendado pagamento = new PagamentoAgendado(cliente, List.of(), tipo, data,
                new BigDecimal("1000.00"), "Caixa");
        pagamento.setStatus(status);
        id(pagamento, id);
        return pagamento;
    }

    private static Cliente cliente(long id) {
        return cliente(id, "Maria");
    }

    private static Cliente cliente(long id, String nome) {
        Cliente cliente = new Cliente(nome, LocalDate.of(2026, 1, 1));
        id(cliente, id);
        return cliente;
    }

    private static TipoServico tipo(long id) {
        return tipo(id, "Benefício");
    }

    private static TipoServico tipo(long id, String nome) {
        TipoServico tipo = new TipoServico(nome, null);
        id(tipo, id);
        return tipo;
    }

    private static void id(EntidadeBase entidade, long valor) {
        try {
            Field campo = EntidadeBase.class.getDeclaredField("id");
            campo.setAccessible(true);
            campo.set(entidade, valor);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
