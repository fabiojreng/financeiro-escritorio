package br.com.escritorio.financeiro.web;

import br.com.escritorio.financeiro.domain.CalculoHonorarios;
import br.com.escritorio.financeiro.domain.Cpf;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.SituacaoHonorarioPagamento;
import br.com.escritorio.financeiro.dto.ValoresHonorario;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFFormulaEvaluator;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.Collator;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.ALTURA_LINHA;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.LINHA_CABECALHO;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.MOEDA;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.ajustar;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.data;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.texto;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.valor;

/**
 * Planilha Excel da agenda de pagamentos no leiaute de impressão comum ({@link LeiauteImpressaoExcel}).
 */
final class AgendaPagamentosExcel {

    static final String ABA = "Pagamentos";
    static final String TABELA = "Pagamentos";
    static final List<String> CABECALHO = List.of(
            "CLIENTE", "CPF", "RESPONSÁVEL", "DIA RECEB.", "BENEFÍCIO",
            "VALOR", "BANCO", "OBSERVAÇÕES", "HONORÁRIO");
    static final String SEM_HONORARIO = "Sem honorário";
    static final short TAMANHO_FONTE = LeiauteImpressaoExcel.TAMANHO_FONTE;

    private static final String VERDE_PAGO = "C6EFCE";
    private static final int COLUNA_VALOR = 5;
    private static final int COLUNA_OBSERVACOES = 7;
    private static final int COLUNA_HONORARIO = 8;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** Acima destas larguras (em caracteres) o texto quebra em mais linhas em vez de ser cortado. */
    private static final int[] LARGURAS_MAXIMAS = {48, 19, 30, 14, 42, 19, 36, 54, 44};

    private AgendaPagamentosExcel() {
    }

    /** @param valores original, recebido e saldo do honorário de cada pagamento, pelo id do pagamento */
    static byte[] gerar(String tituloPeriodo, List<PagamentoAgendado> pagamentos, Map<Long, ValoresHonorario> valores) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            XSSFSheet aba = planilha.createSheet(ABA);
            Estilos estilos = new Estilos(planilha);

            LeiauteImpressaoExcel.escreverCabecalho(aba, CABECALHO, estilos.base.cabecalho);

            List<PagamentoAgendado> porData = porData(pagamentos);
            int[] larguras = larguras(porData, valores);
            int linha = LINHA_CABECALHO + 1;
            for (PagamentoAgendado pagamento : porData) {
                escreverPagamento(aba.createRow(linha++), estilos, larguras, pagamento, valores);
            }

            escreverTotal(aba, estilos.base, linha, pagamentos.size());

            LeiauteImpressaoExcel.aplicarLarguras(aba, larguras);
            aba.createFreezePane(0, 1);
            if (!pagamentos.isEmpty()) {
                LeiauteImpressaoExcel.criarTabela(aba, TABELA, CABECALHO.size(), linha - 1);
            }
            String periodo = tituloPeriodo == null || tituloPeriodo.isBlank()
                    ? "Agenda de pagamentos"
                    : tituloPeriodo;
            LeiauteImpressaoExcel.configurarImpressao(planilha, aba, "Agenda de pagamentos — " + periodo,
                    CABECALHO.size(), linha);
            XSSFFormulaEvaluator.evaluateAllFormulaCells(planilha);

            planilha.write(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível gerar a agenda de pagamentos.", e);
        }
    }

    /** Uma linha por pagamento, da data mais antiga para a mais nova. No mesmo dia, o nome desempata. */
    static List<PagamentoAgendado> porData(List<PagamentoAgendado> pagamentos) {
        Collator nomes = Collator.getInstance(Locale.of("pt", "BR"));
        nomes.setStrength(Collator.PRIMARY);
        return pagamentos.stream()
                .sorted(Comparator
                        .comparing(PagamentoAgendado::getDataRecebimento, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(p -> p.getCliente().getNome(), nomes)
                        .thenComparing(p -> p.getCliente().getId(), Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PagamentoAgendado::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private static void escreverPagamento(Row row, Estilos estilos, int[] larguras, PagamentoAgendado pagamento,
                                          Map<Long, ValoresHonorario> valores) {
        String honorario = situacaoHonorario(pagamento, valores);
        int linhasTexto = LeiauteImpressaoExcel.linhasNecessarias(larguras, pagamento.getCliente().getNome(), null,
                pagamento.getNomesResponsaveis(), null, pagamento.getTipoServico().getNome(), null,
                pagamento.getBanco(), pagamento.getObservacoes(), honorario);
        row.setHeightInPoints(ALTURA_LINHA * linhasTexto);
        boolean pago = honorarioPago(pagamento);
        CellStyle texto = pago ? estilos.textoPago : estilos.base.texto;
        texto(row, 0, pagamento.getCliente().getNome(), texto);
        texto(row, 1, Cpf.formatar(pagamento.getCliente().getCpf()), texto);
        texto(row, 2, pagamento.getNomesResponsaveis(), texto);
        data(row, 3, pagamento.getDataRecebimento(), pago ? estilos.dataPago : estilos.base.data);
        texto(row, 4, pagamento.getTipoServico().getNome(), texto);
        valor(row, COLUNA_VALOR, pagamento.getValor(), pago ? estilos.valorPago : estilos.base.valor);
        texto(row, 6, pagamento.getBanco(), texto);
        texto(row, COLUNA_OBSERVACOES, pagamento.getObservacoes(), texto);
        texto(row, COLUNA_HONORARIO, honorario, estilos.honorario(pagamento));
    }

    /** Largura de cada coluna pelo maior conteúdo, limitada à máxima, mas nunca menor que o cabeçalho. */
    static int[] larguras(List<PagamentoAgendado> pagamentos, Map<Long, ValoresHonorario> valores) {
        int[] larguras = new int[CABECALHO.size()];
        BigDecimal total = BigDecimal.ZERO;
        for (PagamentoAgendado p : pagamentos) {
            ajustar(larguras, 0, p.getCliente().getNome());
            ajustar(larguras, 1, Cpf.formatar(p.getCliente().getCpf()));
            ajustar(larguras, 2, p.getNomesResponsaveis());
            ajustar(larguras, 3, "00/00/0000");
            ajustar(larguras, 4, p.getTipoServico().getNome());
            ajustar(larguras, COLUNA_VALOR, p.getValor() == null ? null : MOEDA.format(p.getValor()));
            ajustar(larguras, 6, p.getBanco());
            ajustar(larguras, COLUNA_OBSERVACOES, p.getObservacoes());
            for (String parte : situacaoHonorario(p, valores).split("\n")) {
                ajustar(larguras, COLUNA_HONORARIO, parte);
            }
            if (p.getValor() != null) {
                total = total.add(p.getValor());
            }
        }
        ajustar(larguras, 0, rotuloTotal(pagamentos.size()));
        ajustar(larguras, COLUNA_VALOR, MOEDA.format(total));
        return LeiauteImpressaoExcel.limitar(larguras, CABECALHO, LARGURAS_MAXIMAS);
    }

    private static void escreverTotal(XSSFSheet aba, LeiauteImpressaoExcel.Estilos estilos, int linha,
                                      int quantidade) {
        Row row = aba.createRow(linha);
        row.setHeightInPoints(ALTURA_LINHA);
        texto(row, 0, rotuloTotal(quantidade), estilos.totalRotulo);
        for (int i = 1; i < COLUNA_VALOR; i++) {
            row.createCell(i).setCellStyle(estilos.totalRotulo);
        }
        Cell celularValor = row.createCell(COLUNA_VALOR);
        celularValor.setCellStyle(estilos.totalValor);
        if (quantidade > 0) {
            celularValor.setCellFormula("SUM(F2:F" + linha + ")");
        } else {
            celularValor.setCellValue(0);
        }
        for (int i = COLUNA_VALOR + 1; i < CABECALHO.size(); i++) {
            row.createCell(i).setCellStyle(estilos.totalRotulo);
        }
    }

    /**
     * Sem valor lançado, ainda não há o que cobrar. No "Parcial" e no pagamento que continua outro
     * honorário, as linhas seguintes separam o valor total, o que foi pago naquele pagamento e quanto
     * ainda falta quitar do acordo.
     */
    static String situacaoHonorario(PagamentoAgendado pagamento, Map<Long, ValoresHonorario> valores) {
        String rotulo = pagamento.getSituacaoHonorario().getRotulo();
        if (pagamento.isContinuacao()) {
            ValoresHonorario v = valorDe(pagamento, valores);
            return v == null ? rotulo : rotulo + resumo(v);
        }
        if (pagamento.getValorHonorario() == null) {
            return SEM_HONORARIO;
        }
        if (pagamento.getSituacaoHonorario() != SituacaoHonorarioPagamento.PARCIAL) {
            return rotulo;
        }
        ValoresHonorario v = valorDe(pagamento, valores);
        if (v == null) {
            v = ValoresHonorario.de(pagamento, null, CalculoHonorarios.pagoDoLancamento(pagamento), 0);
        }
        return rotulo + resumo(v);
    }

    private static ValoresHonorario valorDe(PagamentoAgendado pagamento, Map<Long, ValoresHonorario> valores) {
        if (pagamento.getId() == null || valores == null) {
            return null;
        }
        return valores.get(pagamento.getId());
    }

    /** Valor total, o que entrou neste pagamento e o saldo que ainda falta quitar. */
    private static String resumo(ValoresHonorario v) {
        StringBuilder texto = new StringBuilder();
        if (v.totalDevido() != null) {
            texto.append("\nValor total R$ ").append(MOEDA.format(v.totalDevido()));
        }
        BigDecimal neste = v.pagoNeste() == null ? BigDecimal.ZERO : v.pagoNeste();
        texto.append("\nPago neste pagamento R$ ").append(MOEDA.format(neste));
        if (v.faltaQuitar() != null) {
            texto.append("\nFalta quitar R$ ").append(MOEDA.format(v.faltaQuitar()));
        }
        if (v.totalDevido() != null && v.pagoNeste() != null && v.faltaQuitar() != null
                && v.pagoNeste().add(v.faltaQuitar()).compareTo(v.totalDevido()) != 0) {
            texto.append("\nO saldo desconta tudo o que já foi pago deste honorário.");
        }
        if (v.continuacao() && v.dataOrigem() != null) {
            texto.append("\nHonorário de ").append(DATA.format(v.dataOrigem()));
        }
        return texto.toString();
    }

    /** Honorário lançado (ou acordo continuado) que a cliente já quitou com o escritório. */
    static boolean honorarioPago(PagamentoAgendado pagamento) {
        return (pagamento.getValorHonorario() != null || pagamento.isContinuacao())
                && pagamento.getSituacaoHonorario() == SituacaoHonorarioPagamento.RECEBIDO;
    }

    private static String rotuloTotal(int quantidade) {
        return quantidade == 1 ? "Total (1 pagamento)" : "Total (" + quantidade + " pagamentos)";
    }

    private static final class Estilos {

        final LeiauteImpressaoExcel.Estilos base;
        final Map<SituacaoHonorarioPagamento, CellStyle> honorarios = new EnumMap<>(SituacaoHonorarioPagamento.class);
        final CellStyle semHonorario;
        /** Demais colunas da linha de quem já pagou o honorário, no mesmo verde da situação "Recebido". */
        final CellStyle textoPago;
        final CellStyle dataPago;
        final CellStyle valorPago;

        Estilos(XSSFWorkbook planilha) {
            base = new LeiauteImpressaoExcel.Estilos(planilha, "#,##0.00");
            textoPago = base.comFundo(base.texto, VERDE_PAGO);
            dataPago = base.comFundo(base.data, VERDE_PAGO);
            valorPago = base.comFundo(base.valor, VERDE_PAGO);
            // Cores dos estilos "Bom", "Neutro" e "Ruim" do próprio Excel.
            honorarios.put(SituacaoHonorarioPagamento.RECEBIDO, base.destaque(VERDE_PAGO, "006100"));
            honorarios.put(SituacaoHonorarioPagamento.A_RECEBER, base.destaque("FFEB9C", "9C5700"));
            honorarios.put(SituacaoHonorarioPagamento.EM_ATRASO, base.destaque("FFC7CE", "9C0006"));
            honorarios.put(SituacaoHonorarioPagamento.PARCIAL, base.destaque("DDEBF7", "1F4E78"));
            honorarios.put(SituacaoHonorarioPagamento.NEGOCIADO, base.destaque("E7DEFA", "432874"));
            semHonorario = base.destaque("EDEDED", "595959");
        }

        CellStyle honorario(PagamentoAgendado pagamento) {
            return pagamento.getValorHonorario() == null && !pagamento.isContinuacao()
                    ? semHonorario
                    : honorarios.get(pagamento.getSituacaoHonorario());
        }
    }
}
