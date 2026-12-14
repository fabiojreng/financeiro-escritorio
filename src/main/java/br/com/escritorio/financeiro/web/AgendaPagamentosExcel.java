package br.com.escritorio.financeiro.web;

import br.com.escritorio.financeiro.domain.CalculoHonorarios;
import br.com.escritorio.financeiro.domain.Cliente;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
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
    /** Acima destas larguras (em caracteres) o texto quebra em mais linhas em vez de ser cortado. */
    private static final int[] LARGURAS_MAXIMAS = {48, 19, 30, 14, 42, 19, 36, 54, 22};

    private AgendaPagamentosExcel() {
    }

    /** @param valores original, recebido e saldo do honorário de cada pagamento, pelo id do pagamento */
    static byte[] gerar(String tituloPeriodo, List<PagamentoAgendado> pagamentos, Map<Long, ValoresHonorario> valores) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            XSSFSheet aba = planilha.createSheet(ABA);
            Estilos estilos = new Estilos(planilha);

            LeiauteImpressaoExcel.escreverCabecalho(aba, CABECALHO, estilos.base.cabecalho);

            List<PagamentoAgendado> porCliente = porCliente(pagamentos);
            int[] larguras = larguras(porCliente, valores);
            int linha = LINHA_CABECALHO + 1;
            for (PagamentoAgendado pagamento : porCliente) {
                Row row = aba.createRow(linha++);
                String honorario = situacaoHonorario(pagamento, valores);
                int linhasTexto = Math.max(honorario.split("\n").length,
                        LeiauteImpressaoExcel.linhasNecessarias(larguras, pagamento.getCliente().getNome(), null,
                                pagamento.getNomesResponsaveis(), null, pagamento.getTipoServico().getNome(), null,
                                pagamento.getBanco(), pagamento.getObservacoes()));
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

    /**
     * Pagamentos do mesmo cliente juntos, do mais antigo ao mais novo. Os blocos seguem a data mais
     * antiga de cada cliente no período, não o alfabeto. Pessoas diferentes com o mesmo nome não se
     * misturam. A lista na tela continua por dia.
     */
    static List<PagamentoAgendado> porCliente(List<PagamentoAgendado> pagamentos) {
        Collator nomes = Collator.getInstance(Locale.of("pt", "BR"));
        nomes.setStrength(Collator.PRIMARY);
        Map<Object, List<PagamentoAgendado>> grupos = new LinkedHashMap<>();
        for (PagamentoAgendado pagamento : pagamentos) {
            grupos.computeIfAbsent(chaveCliente(pagamento.getCliente()), chave -> new ArrayList<>()).add(pagamento);
        }
        Comparator<PagamentoAgendado> porData = Comparator
                .comparing(PagamentoAgendado::getDataRecebimento, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PagamentoAgendado::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        List<List<PagamentoAgendado>> blocos = new ArrayList<>();
        for (List<PagamentoAgendado> grupo : grupos.values()) {
            grupo.sort(porData);
            blocos.add(grupo);
        }
        blocos.sort(Comparator
                .comparing((List<PagamentoAgendado> bloco) -> dataMaisAntiga(bloco),
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(bloco -> bloco.get(0).getCliente().getNome(), nomes)
                .thenComparing(bloco -> bloco.get(0).getCliente().getId(),
                        Comparator.nullsLast(Comparator.naturalOrder())));
        List<PagamentoAgendado> ordenados = new ArrayList<>();
        for (List<PagamentoAgendado> bloco : blocos) {
            ordenados.addAll(bloco);
        }
        return ordenados;
    }

    /** Cliente com id; sem id (só em teste) fica no próprio grupo, sem se juntar a outro homônimo. */
    private static Object chaveCliente(Cliente cliente) {
        return cliente.getId() != null ? cliente.getId() : System.identityHashCode(cliente);
    }

    private static LocalDate dataMaisAntiga(List<PagamentoAgendado> bloco) {
        return bloco.isEmpty() ? null : bloco.get(0).getDataRecebimento();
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
     * Se a cliente já quitou o honorário com o escritório; sem valor lançado, ainda não há o que cobrar.
     * No "Parcial", as linhas seguintes mostram quanto já foi pago e quanto falta. O pagamento que continua
     * outro honorário mostra a situação da dívida, o que foi pago neste crédito e o que falta no acordo,
     * sem a data do pagamento de origem.
     */
    static String situacaoHonorario(PagamentoAgendado pagamento, Map<Long, ValoresHonorario> valores) {
        String rotulo = pagamento.getSituacaoHonorario().getRotulo();
        if (pagamento.isContinuacao()) {
            ValoresHonorario v = pagamento.getId() == null ? null : valores.get(pagamento.getId());
            StringBuilder texto = new StringBuilder(rotulo);
            if (pagamento.getValorHonorarioPago() != null) {
                texto.append("\nPago R$ ").append(MOEDA.format(pagamento.getValorHonorarioPago()));
            }
            if (v != null && v.saldoAcordo() != null && v.saldoAcordo().signum() > 0) {
                texto.append("\nFalta R$ ").append(MOEDA.format(v.saldoAcordo()));
            }
            return texto.toString();
        }
        if (pagamento.getValorHonorario() == null) {
            return SEM_HONORARIO;
        }
        if (pagamento.getSituacaoHonorario() != SituacaoHonorarioPagamento.PARCIAL) {
            return rotulo;
        }
        ValoresHonorario v = pagamento.getId() == null ? null : valores.get(pagamento.getId());
        if (v == null) {
            v = ValoresHonorario.de(pagamento, null, CalculoHonorarios.pagoDoLancamento(pagamento), 0);
        }
        return rotulo + "\nPago R$ " + MOEDA.format(v.recebido()) + "\nFalta R$ " + MOEDA.format(v.saldo());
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
