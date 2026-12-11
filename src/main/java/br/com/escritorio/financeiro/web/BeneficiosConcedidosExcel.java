package br.com.escritorio.financeiro.web;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.Cpf;
import br.com.escritorio.financeiro.domain.PrimeiraParcela;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.ALTURA_LINHA;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.LINHA_CABECALHO;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.ajustar;
import static br.com.escritorio.financeiro.web.LeiauteImpressaoExcel.texto;

/**
 * Planilha Excel dos benefícios já concedidos, no leiaute de impressão comum
 * ({@link LeiauteImpressaoExcel}). Sai o que a lista está mostrando: o mês e os filtros aplicados.
 */
final class BeneficiosConcedidosExcel {

    static final String ABA = "Benefícios concedidos";
    static final String TABELA = "BeneficiosConcedidos";
    static final List<String> CABECALHO = List.of("CLIENTE", "CPF", "BENEFÍCIO", "RESPONSÁVEL", "PAGAMENTO");

    /** Acima destas larguras (em caracteres) o texto quebra em mais linhas em vez de ser cortado. */
    private static final int[] LARGURAS_MAXIMAS = {48, 19, 42, 30, 32};

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static final String SEM_PAGAMENTO = "Sem pagamento";

    /** Mesmo verde da linha de quem já pagou o honorário na agenda de pagamentos. */
    private static final String VERDE_RECEBEU = "C6EFCE";

    static String recebeuEm(LocalDate data) {
        return "Recebeu em " + DATA.format(data);
    }

    static String naAgendaEm(LocalDate data) {
        return "Na agenda em " + DATA.format(data);
    }

    private BeneficiosConcedidosExcel() {
    }

    static byte[] gerar(String tituloPeriodo, List<BeneficioConcedido> beneficios) {
        try (XSSFWorkbook planilha = new XSSFWorkbook(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            XSSFSheet aba = planilha.createSheet(ABA);
            LeiauteImpressaoExcel.Estilos estilos = new LeiauteImpressaoExcel.Estilos(planilha, "#,##0.00");
            CellStyle textoRecebeu = estilos.comFundo(estilos.texto, VERDE_RECEBEU);

            LeiauteImpressaoExcel.escreverCabecalho(aba, CABECALHO, estilos.cabecalho);

            int[] larguras = larguras(beneficios);
            int linha = LINHA_CABECALHO + 1;
            for (BeneficioConcedido beneficio : beneficios) {
                Row row = aba.createRow(linha++);
                String cliente = beneficio.getCliente().getNome();
                String tipo = beneficio.getTipoServico().getNome();
                String responsavel = responsavel(beneficio);
                String pagamento = pagamento(beneficio);
                row.setHeightInPoints(ALTURA_LINHA * LeiauteImpressaoExcel.linhasNecessarias(larguras,
                        cliente, null, tipo, responsavel, pagamento));
                CellStyle texto = beneficio.isRecebeu() ? textoRecebeu : estilos.texto;
                texto(row, 0, cliente, texto);
                texto(row, 1, Cpf.formatar(beneficio.getCliente().getCpf()), texto);
                texto(row, 2, tipo, texto);
                texto(row, 3, responsavel, texto);
                texto(row, 4, pagamento, texto);
            }

            Row total = aba.createRow(linha);
            total.setHeightInPoints(ALTURA_LINHA);
            texto(total, 0, rotuloTotal(beneficios.size()), estilos.totalRotulo);
            for (int i = 1; i < CABECALHO.size(); i++) {
                total.createCell(i).setCellStyle(estilos.totalRotulo);
            }
            aba.addMergedRegion(new CellRangeAddress(linha, linha, 0, CABECALHO.size() - 1));

            LeiauteImpressaoExcel.aplicarLarguras(aba, larguras);
            aba.createFreezePane(0, 1);
            if (!beneficios.isEmpty()) {
                LeiauteImpressaoExcel.criarTabela(aba, TABELA, CABECALHO.size(), linha - 1);
            }
            String periodo = tituloPeriodo == null || tituloPeriodo.isBlank()
                    ? "Benefícios concedidos" : tituloPeriodo;
            LeiauteImpressaoExcel.configurarImpressao(planilha, aba, "Benefícios concedidos — " + periodo,
                    CABECALHO.size(), linha);

            planilha.write(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível gerar a planilha de benefícios concedidos.", e);
        }
    }

    /** Largura de cada coluna pelo maior conteúdo, limitada à máxima, mas nunca menor que o cabeçalho. */
    static int[] larguras(List<BeneficioConcedido> beneficios) {
        int[] larguras = new int[CABECALHO.size()];
        for (BeneficioConcedido beneficio : beneficios) {
            ajustar(larguras, 0, beneficio.getCliente().getNome());
            ajustar(larguras, 1, Cpf.formatar(beneficio.getCliente().getCpf()));
            ajustar(larguras, 2, beneficio.getTipoServico().getNome());
            ajustar(larguras, 3, responsavel(beneficio));
            ajustar(larguras, 4, pagamento(beneficio));
        }
        return LeiauteImpressaoExcel.limitar(larguras, CABECALHO, LARGURAS_MAXIMAS);
    }

    private static String responsavel(BeneficioConcedido beneficio) {
        String nome = beneficio.getResponsavelExibido();
        return nome == null || nome.isBlank() ? "—" : nome;
    }

    private static String pagamento(BeneficioConcedido beneficio) {
        List<PrimeiraParcela> linhas = beneficio.getPagamentos();
        if (linhas != null && !linhas.isEmpty()) {
            boolean varios = linhas.size() > 1;
            return linhas.stream().map(parcela -> linha(parcela, varios)).collect(Collectors.joining("\n"));
        }
        PrimeiraParcela parcela = beneficio.getPrimeiraParcela();
        return parcela == null ? SEM_PAGAMENTO : linha(parcela, false);
    }

    private static String linha(PrimeiraParcela parcela, boolean comBeneficio) {
        String texto = parcela.isRecebeu() ? recebeuEm(parcela.data()) : naAgendaEm(parcela.data());
        if (!comBeneficio || parcela.beneficio() == null || parcela.beneficio().isBlank()) {
            return texto;
        }
        return texto + " · " + parcela.beneficio();
    }

    private static String rotuloTotal(int quantidade) {
        return quantidade == 1 ? "Total (1 benefício)" : "Total (" + quantidade + " benefícios)";
    }
}
