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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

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
    private static final int[] LARGURAS_MAXIMAS = {48, 19, 30, 16, 42, 19, 36, 54, 54};
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private AgendaPagamentosExcel() {
    }

    /** @param valores original, recebido e saldo do honorário de cada pagamento, pelo id do pagamento */
    static byte[] gerar(String tituloPeriodo, List<PagamentoAgendado> pagamentos, Map<Long, ValoresHonorario> valores) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            XSSFSheet aba = planilha.createSheet(ABA);
            Estilos estilos = new Estilos(planilha);

            LeiauteImpressaoExcel.escreverCabecalho(aba, CABECALHO, estilos.base.cabecalho);

            List<List<PagamentoAgendado>> blocos = blocos(pagamentos);
            int[] larguras = larguras(pagamentos, valores);
            int linha = LINHA_CABECALHO + 1;
            BigDecimal soma = BigDecimal.ZERO;
            for (List<PagamentoAgendado> bloco : blocos) {
                escreverCliente(aba, estilos, larguras, linha++, bloco, valores);
                for (PagamentoAgendado pagamento : bloco) {
                    if (pagamento.getValor() != null) {
                        soma = soma.add(pagamento.getValor());
                    }
                }
            }

            escreverTotal(aba, estilos.base, linha, pagamentos.size(), soma);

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
     * Um bloco por cliente, pagamentos do mais antigo ao mais novo. Os blocos seguem a data mais
     * antiga de cada cliente no período, não o alfabeto. Pessoas diferentes com o mesmo nome não se
     * misturam. A lista na tela continua por dia.
     */
    static List<List<PagamentoAgendado>> blocos(List<PagamentoAgendado> pagamentos) {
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
        return blocos;
    }

    /** Uma linha do cliente. Vários pagamentos do período ficam na mesma linha, numerados na mesma ordem. */
    private static void escreverCliente(XSSFSheet aba, Estilos estilos, int[] larguras, int linha,
                                        List<PagamentoAgendado> bloco, Map<Long, ValoresHonorario> valores) {
        PagamentoAgendado primeiro = bloco.get(0);
        Row row = aba.createRow(linha);
        if (bloco.size() == 1) {
            escreverPagamentoUnico(row, estilos, larguras, primeiro, valores);
            return;
        }
        String responsaveis = textoDoBloco(bloco.stream().map(PagamentoAgendado::getNomesResponsaveis).toList(), true);
        String dias = numerar(bloco.stream()
                .map(p -> p.getDataRecebimento() == null ? "—" : DATA.format(p.getDataRecebimento())).toList());
        String beneficios = textoDoBloco(bloco.stream().map(p -> p.getTipoServico().getNome()).toList(), true);
        String valoresTexto = numerar(bloco.stream()
                .map(p -> p.getValor() == null ? "—" : MOEDA.format(p.getValor())).toList());
        String bancos = textoDoBloco(bloco.stream().map(PagamentoAgendado::getBanco).toList(), true);
        String observacoes = textoDoBloco(bloco.stream().map(PagamentoAgendado::getObservacoes).toList(), false);
        String honorario = numerar(bloco.stream()
                .map(p -> situacaoHonorario(p, valores).replace("\n", " · ")).toList());
        int linhasTexto = LeiauteImpressaoExcel.linhasNecessarias(larguras, primeiro.getCliente().getNome(), null,
                responsaveis, dias, beneficios, valoresTexto, bancos, observacoes, honorario);
        row.setHeightInPoints(ALTURA_LINHA * linhasTexto);
        boolean pago = bloco.stream().allMatch(AgendaPagamentosExcel::honorarioPago);
        CellStyle texto = pago ? estilos.textoPago : estilos.base.texto;
        texto(row, 0, primeiro.getCliente().getNome(), texto);
        texto(row, 1, Cpf.formatar(primeiro.getCliente().getCpf()), texto);
        texto(row, 2, responsaveis, texto);
        texto(row, 3, dias, texto);
        texto(row, 4, beneficios, texto);
        texto(row, COLUNA_VALOR, valoresTexto, pago ? estilos.textoPago : estilos.base.texto);
        texto(row, 6, bancos, texto);
        texto(row, COLUNA_OBSERVACOES, observacoes, texto);
        texto(row, COLUNA_HONORARIO, honorario, estilos.honorarioDoGrupo(bloco));
    }

    private static void escreverPagamentoUnico(Row row, Estilos estilos, int[] larguras, PagamentoAgendado pagamento,
                                                Map<Long, ValoresHonorario> valores) {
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

    /** Se todos os textos são iguais, mostra uma vez. Senão, numera na ordem dos pagamentos. */
    private static String textoDoBloco(List<String> textos, boolean repetidoViraUm) {
        if (repetidoViraUm && iguais(textos)) {
            String unico = textos.get(0);
            return unico == null || unico.isBlank() ? null : unico;
        }
        return numerar(textos);
    }

    private static String numerar(List<String> textos) {
        StringBuilder saida = new StringBuilder();
        for (int i = 0; i < textos.size(); i++) {
            if (i > 0) {
                saida.append('\n');
            }
            String texto = textos.get(i);
            saida.append(i + 1).append(". ").append(texto == null || texto.isBlank() ? "—" : texto.trim());
        }
        return saida.toString();
    }

    private static boolean iguais(List<String> textos) {
        String primeiro = textos.get(0) == null ? "" : textos.get(0).trim();
        for (String texto : textos) {
            if (!Objects.equals(primeiro, texto == null ? "" : texto.trim())) {
                return false;
            }
        }
        return true;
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
            ajustar(larguras, 3, "1. 00/00/0000");
            ajustar(larguras, 4, p.getTipoServico().getNome());
            ajustar(larguras, COLUNA_VALOR, p.getValor() == null ? null : MOEDA.format(p.getValor()));
            ajustar(larguras, 6, p.getBanco());
            ajustar(larguras, COLUNA_OBSERVACOES, p.getObservacoes());
            for (String parte : situacaoHonorario(p, valores).replace("\n", " · ").split("\n")) {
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
                                      int quantidade, BigDecimal soma) {
        Row row = aba.createRow(linha);
        row.setHeightInPoints(ALTURA_LINHA);
        texto(row, 0, rotuloTotal(quantidade), estilos.totalRotulo);
        for (int i = 1; i < COLUNA_VALOR; i++) {
            row.createCell(i).setCellStyle(estilos.totalRotulo);
        }
        Cell celularValor = row.createCell(COLUNA_VALOR);
        celularValor.setCellStyle(estilos.totalValor);
        celularValor.setCellValue(soma.doubleValue());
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

        /** Vários pagamentos na mesma célula: a cor só vale quando todos estão na mesma situação. */
        CellStyle honorarioDoGrupo(List<PagamentoAgendado> bloco) {
            CellStyle estilo = honorario(bloco.get(0));
            for (PagamentoAgendado pagamento : bloco) {
                if (honorario(pagamento) != estilo) {
                    return base.texto;
                }
            }
            return estilo;
        }
    }
}
