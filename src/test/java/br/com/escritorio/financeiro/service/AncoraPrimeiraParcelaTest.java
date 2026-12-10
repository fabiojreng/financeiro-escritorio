package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.Cliente;
import br.com.escritorio.financeiro.domain.EntidadeBase;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.StatusPagamento;
import br.com.escritorio.financeiro.domain.TipoServico;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AncoraPrimeiraParcelaTest {

    private final YearMonth novembro = YearMonth.of(2026, 11);
    private final Cliente maria = cliente(10L);
    private final TipoServico maternidade = tipo(1L);
    private final TipoServico bpc = tipo(2L);

    @Test
    void pagamentoNoMesAncoraEOAnteriorFicaDeFora() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado anterior = pagamento(5L, maria, maternidade, novembro.minusMonths(1).atEndOfMonth(),
                StatusPagamento.RECEBIDO);
        PagamentoAgendado noDia = pagamento(6L, maria, maternidade, novembro.atDay(1), StatusPagamento.AGENDADO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(anterior, noDia));

        assertThat(beneficio.isNaAgenda()).isTrue();
        assertThat(beneficio.getPrimeiraParcela().pagamentoId()).isEqualTo(noDia.getId());
        assertThat(beneficio.isRecebeu()).isFalse();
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
    void concessaoMaisAntigaFicaComOPagamentoEASeguinteUsaOQueSobrar() {
        BeneficioConcedido outubro = concessao(1L, maria, maternidade, novembro.minusMonths(1));
        BeneficioConcedido deNovembro = concessao(2L, maria, maternidade, novembro);
        PagamentoAgendado emNovembro = pagamento(5L, maria, maternidade, novembro.atDay(8), StatusPagamento.AGENDADO);
        PagamentoAgendado emDezembro = pagamento(6L, maria, maternidade, novembro.plusMonths(1).atDay(4),
                StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(deNovembro, outubro), List.of(emDezembro, emNovembro));

        assertThat(outubro.getPrimeiraParcela().pagamentoId()).isEqualTo(emNovembro.getId());
        assertThat(outubro.isNaAgenda()).isTrue();
        assertThat(deNovembro.getPrimeiraParcela().pagamentoId()).isEqualTo(emDezembro.getId());
        assertThat(deNovembro.isRecebeu()).isTrue();
    }

    @Test
    void semParcelaLivreAConcessaoSeguinteFicaSemPagamento() {
        BeneficioConcedido outubro = concessao(1L, maria, maternidade, novembro.minusMonths(1));
        BeneficioConcedido deNovembro = concessao(2L, maria, maternidade, novembro);
        PagamentoAgendado emNovembro = pagamento(5L, maria, maternidade, novembro.atDay(8), StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(outubro, deNovembro), List.of(emNovembro));

        assertThat(outubro.isRecebeu()).isTrue();
        assertThat(deNovembro.isComPagamento()).isFalse();
    }

    @Test
    void pagamentoDeOutroBeneficioNaoAncora() {
        BeneficioConcedido beneficio = concessao(1L, maria, maternidade, novembro);
        PagamentoAgendado outro = pagamento(5L, maria, bpc, novembro.atDay(10), StatusPagamento.RECEBIDO);

        AncoraPrimeiraParcela.distribuir(List.of(beneficio), List.of(outro));

        assertThat(beneficio.isComPagamento()).isFalse();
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
        Cliente cliente = new Cliente("Maria", LocalDate.of(2026, 1, 1));
        id(cliente, id);
        return cliente;
    }

    private static TipoServico tipo(long id) {
        TipoServico tipo = new TipoServico("Benefício", null);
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
