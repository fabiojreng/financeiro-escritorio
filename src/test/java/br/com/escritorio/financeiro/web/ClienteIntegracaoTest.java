package br.com.escritorio.financeiro.web;

import br.com.escritorio.financeiro.IntegracaoTest;
import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.Cliente;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.Responsavel;
import br.com.escritorio.financeiro.domain.TipoServico;
import br.com.escritorio.financeiro.repository.BeneficioConcedidoRepository;
import br.com.escritorio.financeiro.repository.ClienteRepository;
import br.com.escritorio.financeiro.repository.PagamentoAgendadoRepository;
import br.com.escritorio.financeiro.repository.ResponsavelRepository;
import br.com.escritorio.financeiro.repository.TipoServicoRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static br.com.escritorio.financeiro.security.UsuariosDeTeste.operador;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class ClienteIntegracaoTest extends IntegracaoTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ClienteRepository clienteRepository;
    @Autowired
    private BeneficioConcedidoRepository beneficioRepository;
    @Autowired
    private PagamentoAgendadoRepository pagamentoRepository;
    @Autowired
    private ResponsavelRepository responsavelRepository;
    @Autowired
    private TipoServicoRepository tipoServicoRepository;

    @Test
    void cadastraClienteComCpfFormatadoEMostraAFicha() throws Exception {
        mvc.perform(post("/clientes").with(operador()).with(csrf())
                        .param("nome", "Maria Aparecida Teste").param("cpf", "529.982.247-25")
                        .param("telefone", "(11) 98888-7777").param("dataCadastro", "2026-10-01"))
                .andExpect(redirectedUrlPattern("/clientes/*"));

        Cliente salvo = clienteRepository.findByCpf("52998224725").orElseThrow();
        assertThat(salvo.getNome()).isEqualTo("MARIA APARECIDA TESTE");

        mvc.perform(get("/clientes/{id}", salvo.getId()).with(operador()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsStringIgnoringCase("529.982.247-25"),
                        containsStringIgnoringCase("01/10/2026"),
                        containsStringIgnoringCase("Cliente &#39;MARIA APARECIDA TESTE&#39; cadastrado."))));
    }

    @Test
    void nomeVazioERejeitado() throws Exception {
        mvc.perform(post("/clientes").with(operador()).with(csrf())
                        .param("nome", " ").param("dataCadastro", "2026-10-01"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "nome"))
                .andExpect(content().string(containsStringIgnoringCase("Informe o nome do cliente.")));
    }

    @Test
    void cpfDuplicadoEBloqueadoComLinkParaOClienteExistente() throws Exception {
        Cliente existente = salvar("Cliente Original Teste", "11144477735");

        mvc.perform(post("/clientes").with(operador()).with(csrf())
                        .param("nome", "Outro Nome").param("cpf", "111.444.777-35").param("dataCadastro", "2026-10-01"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "cpf"))
                .andExpect(content().string(allOf(
                        containsStringIgnoringCase("Já existe um cliente cadastrado com este CPF."),
                        containsStringIgnoringCase("/clientes/" + existente.getId()),
                        containsStringIgnoringCase("Cliente Original Teste"))));
    }

    @Test
    void clientesSemCpfPodemSerCadastradosVariasVezes() {
        salvar("Sem CPF Um", null);
        salvar("Sem CPF Dois", null);
        clienteRepository.flush();
    }

    @Test
    void bancoImpedeCpfDuplicadoMesmoSemPassarPeloServico() {
        salvar("Primeiro Teste", "12345678909");
        clienteRepository.flush();

        assertThatThrownBy(() -> {
            salvar("Segundo Teste", "12345678909");
            clienteRepository.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void pesquisaPorNomeSemAcentoEPorParteDoCpf() throws Exception {
        salvar("João Acentuação Teste", "52998224725");
        salvar("Pedro Outro Teste", null);

        mvc.perform(get("/clientes").param("busca", "joao acentuacao").with(operador()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsStringIgnoringCase("João Acentuação Teste"),
                        not(containsStringIgnoringCase("Pedro Outro Teste")))));

        mvc.perform(get("/clientes").param("busca", "982.247").with(operador()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsStringIgnoringCase("João Acentuação Teste")));
    }

    @Test
    void filtroDeObservacaoIgnoraAcentosEMaiusculas() throws Exception {
        salvar("Maria Observação Teste", null).setObservacoes("Indicada pela Associação do bairro.");
        salvar("Ana Observação Teste", null);

        mvc.perform(get("/clientes").param("busca", "Observação Teste").param("observacao", "ASSOCIACAO")
                        .with(operador()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsStringIgnoringCase("Maria Observação Teste"),
                        containsStringIgnoringCase("Indicada pela Associação do bairro."),
                        not(containsStringIgnoringCase("Ana Observação Teste")))));
    }

    @Test
    void filtroDeSituacaoSeparaAtivosEInativos() throws Exception {
        Cliente inativo = salvar("Inativo Filtro Teste", null);
        inativo.setAtivo(false);

        mvc.perform(get("/clientes").param("busca", "Filtro Teste").with(operador()))
                .andExpect(content().string(not(containsStringIgnoringCase("Inativo Filtro Teste"))));

        mvc.perform(get("/clientes").param("busca", "Filtro Teste").param("situacao", "INATIVOS")
                        .with(operador()))
                .andExpect(content().string(containsStringIgnoringCase("Inativo Filtro Teste")));
    }

    @Test
    void dataDeCadastroNoFuturoERejeitada() throws Exception {
        mvc.perform(post("/clientes").with(operador()).with(csrf())
                        .param("nome", "Futuro").param("dataCadastro", LocalDate.now().plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "dataCadastro"));
    }

    @Test
    void excluiClienteSemPagamentoELevaOsBeneficiosConcedidos() throws Exception {
        Cliente cliente = salvar("Cliente Excluir Teste", null);
        TipoServico maternidade = tipoServicoRepository.save(new TipoServico("Maternidade Excluir Cliente", null));
        beneficioRepository.save(new BeneficioConcedido(cliente, maternidade, null, YearMonth.of(2026, 11)));

        mvc.perform(get("/clientes/{id}", cliente.getId()).with(operador()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsStringIgnoringCase("Excluir cliente")));

        mvc.perform(post("/clientes/{id}/excluir", cliente.getId()).with(operador()).with(csrf())
                        .param("motivo", "cadastrado em duplicidade"))
                .andExpect(redirectedUrl("/clientes"))
                .andExpect(flash().attributeExists("sucesso"));

        assertThat(clienteRepository.findById(cliente.getId())).isEmpty();
        assertThat(beneficioRepository.findByClienteIdOrderByCompetenciaAscIdAsc(cliente.getId())).isEmpty();
    }

    @Test
    void naoExcluiClienteQueTemPagamento() throws Exception {
        Cliente cliente = salvar("Cliente Com Pagamento Teste", null);
        Responsavel ana = responsavelRepository.save(new Responsavel("Ana Excluir Cliente", null));
        TipoServico maternidade = tipoServicoRepository.save(new TipoServico("Maternidade Com Pagamento", null));
        pagamentoRepository.save(new PagamentoAgendado(cliente, List.of(ana), maternidade,
                LocalDate.of(2026, 11, 24), new BigDecimal("1000.00"), null));

        mvc.perform(get("/clientes/{id}", cliente.getId()).with(operador()))
                .andExpect(content().string(containsStringIgnoringCase("tem pagamentos na agenda")));

        mvc.perform(post("/clientes/{id}/excluir", cliente.getId()).with(operador()).with(csrf())
                        .param("motivo", "quero apagar mesmo assim"))
                .andExpect(redirectedUrl("/clientes/" + cliente.getId()))
                .andExpect(flash().attributeExists("erro"));

        assertThat(clienteRepository.findById(cliente.getId())).isPresent();
    }

    private Cliente salvar(String nome, String cpf) {
        Cliente cliente = new Cliente(nome, LocalDate.of(2026, 10, 1));
        cliente.setCpf(cpf);
        return clienteRepository.save(cliente);
    }
}
