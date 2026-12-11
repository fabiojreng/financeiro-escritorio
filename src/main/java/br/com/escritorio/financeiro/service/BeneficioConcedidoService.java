package br.com.escritorio.financeiro.service;

import br.com.escritorio.financeiro.domain.AcaoAuditoria;
import br.com.escritorio.financeiro.domain.Auditoria;
import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import br.com.escritorio.financeiro.domain.Cliente;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.Responsavel;
import br.com.escritorio.financeiro.domain.TipoServico;
import br.com.escritorio.financeiro.repository.ClienteRepository;
import br.com.escritorio.financeiro.dto.BeneficioConcedidoForm;
import br.com.escritorio.financeiro.dto.FiltroBeneficiosConcedidos;
import br.com.escritorio.financeiro.dto.FiltroPagamentoConcedido;
import br.com.escritorio.financeiro.dto.ResumoBeneficiosConcedidos;
import br.com.escritorio.financeiro.repository.BeneficioConcedidoRepository;
import br.com.escritorio.financeiro.repository.PagamentoAgendadoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Benefícios já concedidos, lançados mês a mês, separados da agenda de pagamentos. */
@Service
public class BeneficioConcedidoService {

    public static final String ENTIDADE = "Benefício concedido";

    private static final String ORIGEM = "controle de benefícios concedidos";
    private static final String CAMPO_NOME = "nomeCliente";
    private static final String CAMPO_CPF = "cpf";
    private static final int DIGITOS_MINIMOS_BUSCA_CPF = 3;

    private final BeneficioConcedidoRepository beneficioRepository;
    private final PagamentoAgendadoRepository pagamentoRepository;
    private final ClienteRepository clienteRepository;
    private final TipoServicoService tipoServicoService;
    private final ResponsavelService responsavelService;
    private final ClienteService clienteService;
    private final AuditoriaService auditoriaService;
    private final Clock relogio;

    public BeneficioConcedidoService(BeneficioConcedidoRepository beneficioRepository,
                                     PagamentoAgendadoRepository pagamentoRepository,
                                     ClienteRepository clienteRepository,
                                     TipoServicoService tipoServicoService, ResponsavelService responsavelService,
                                     ClienteService clienteService, AuditoriaService auditoriaService, Clock relogio) {
        this.beneficioRepository = beneficioRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.clienteRepository = clienteRepository;
        this.tipoServicoService = tipoServicoService;
        this.responsavelService = responsavelService;
        this.clienteService = clienteService;
        this.auditoriaService = auditoriaService;
        this.relogio = relogio;
    }

    public LocalDate hoje() {
        return LocalDate.now(relogio);
    }

    @Transactional(readOnly = true)
    public BeneficioConcedido buscar(Long id) {
        BeneficioConcedido beneficio = beneficioRepository.findComDetalhesById(id)
                .orElseThrow(() -> new RegistroNaoEncontradoException("Benefício concedido não encontrado."));
        marcarPagamentos(List.of(beneficio));
        return beneficio;
    }

    @Transactional(readOnly = true)
    public ResumoBeneficiosConcedidos pesquisar(FiltroBeneficiosConcedidos filtro) {
        String termo = filtro.getBusca() == null ? "" : filtro.getBusca().trim();
        String digitos = termo.replaceAll("[\\s.\\-]", "");
        String padraoCpf = digitos.matches("\\d{" + DIGITOS_MINIMOS_BUSCA_CPF + ",11}") ? "%" + digitos + "%" : "";
        List<BeneficioConcedido> beneficios = beneficioRepository.pesquisar(filtro.getMes().atDay(1),
                Textos.padraoBusca(termo), padraoCpf, filtro.getTipoServicoId(), null);
        marcarPagamentos(beneficios);
        if (filtro.getResponsavelId() != null) {
            Long responsavelId = filtro.getResponsavelId();
            beneficios = beneficios.stream().filter(beneficio -> beneficio.temResponsavel(responsavelId)).toList();
        }
        int semPagamento = 0;
        int naAgenda = 0;
        int recebeu = 0;
        for (BeneficioConcedido beneficio : beneficios) {
            if (beneficio.isRecebeu()) {
                recebeu++;
            } else if (beneficio.isNaAgenda()) {
                naAgenda++;
            } else {
                semPagamento++;
            }
        }
        if (filtro.getPagamento() != FiltroPagamentoConcedido.TODOS) {
            beneficios = beneficios.stream().filter(filtro.getPagamento()::aceita).toList();
        }
        return new ResumoBeneficiosConcedidos(beneficios, semPagamento, naAgenda, recebeu);
    }

    /**
     * Cada benefício fica com todos os pagamentos da pessoa: o próprio cadastro e o outro de nome
     * igual ou só mais longo, em qualquer data e qualquer benefício.
     */
    private void marcarPagamentos(List<BeneficioConcedido> beneficios) {
        if (beneficios.isEmpty()) {
            return;
        }
        List<Long> clientes = beneficios.stream().map(b -> b.getCliente().getId()).distinct().toList();
        Map<Long, List<Long>> pagamentoNoOutroCliente = pagamentoNoOutroCadastro(beneficios);
        List<Long> clientesDosPagamentos = new ArrayList<>(clientes);
        pagamentoNoOutroCliente.values().forEach(clientesDosPagamentos::addAll);
        AncoraPrimeiraParcela.distribuir(beneficios,
                pagamentoRepository.candidatosAPrimeiraParcela(clientesDosPagamentos),
                pagamentoNoOutroCliente);
    }

    /** Pagamentos da pessoa deste benefício, com responsáveis, para a ficha. */
    @Transactional(readOnly = true)
    public List<PagamentoAgendado> pagamentos(BeneficioConcedido beneficio) {
        List<Long> ids = new ArrayList<>();
        ids.add(beneficio.getCliente().getId());
        pagamentoNoOutroCadastro(List.of(beneficio)).values().forEach(ids::addAll);
        return ids.stream()
                .distinct()
                .flatMap(id -> pagamentoRepository.findByClienteIdOrderByDataRecebimentoDescIdDesc(id).stream())
                .sorted(Comparator.comparing(PagamentoAgendado::getDataRecebimento)
                        .thenComparing(PagamentoAgendado::getId))
                .toList();
    }

    /**
     * Outros cadastros da mesma pessoa: nome igual, ou um nome só acrescenta sobrenome ao outro.
     * CPF diferente nos dois cadastros impede a junção.
     */
    private Map<Long, List<Long>> pagamentoNoOutroCadastro(List<BeneficioConcedido> concessoes) {
        List<Long> ids = concessoes.stream().map(b -> b.getCliente().getId()).distinct().toList();
        Map<Long, Cliente> origem = new HashMap<>();
        for (BeneficioConcedido beneficio : concessoes) {
            origem.putIfAbsent(beneficio.getCliente().getId(), beneficio.getCliente());
        }
        List<Cliente> parecidos = clienteRepository.nomesQueCompletam(ids);
        Map<Long, List<Long>> empresta = new HashMap<>();
        for (Long id : ids) {
            Cliente deste = origem.get(id);
            List<Long> outros = parecidos.stream()
                    .filter(cliente -> NomesParecidos.mesmaPessoa(deste.getNome(), cliente.getNome()))
                    .filter(cliente -> cpfNaoContradiz(deste, cliente))
                    .map(Cliente::getId)
                    .distinct()
                    .toList();
            if (!outros.isEmpty()) {
                empresta.put(id, outros);
            }
        }
        return empresta;
    }

    private static boolean cpfNaoContradiz(Cliente a, Cliente b) {
        String deste = digitos(a.getCpf());
        String outro = digitos(b.getCpf());
        return deste.isEmpty() || outro.isEmpty() || deste.equals(outro);
    }

    private static String digitos(String cpf) {
        return cpf == null ? "" : cpf.replaceAll("\\D", "");
    }

    @Transactional(readOnly = true)
    public List<Auditoria> historico(Long id) {
        return auditoriaService.historico(ENTIDADE, id);
    }

    @Transactional(readOnly = true)
    public long contar(YearMonth mes) {
        return beneficioRepository.countByCompetencia(mes.atDay(1));
    }

    @Transactional
    public BeneficioConcedido criar(BeneficioConcedidoForm form) {
        Cliente cliente = cliente(form);
        BeneficioConcedido beneficio = new BeneficioConcedido(cliente, tipo(form.getTipoServicoId(), null),
                responsavel(form.getResponsavelId(), null), form.getCompetencia());
        beneficioRepository.save(beneficio);
        auditoriaService.registrar(AcaoAuditoria.CRIACAO, ENTIDADE, beneficio.getId(),
                descricao(beneficio) + " registrado.");
        return beneficio;
    }

    @Transactional
    public BeneficioConcedido atualizar(Long id, BeneficioConcedidoForm form) {
        BeneficioConcedido beneficio = buscar(id);
        List<String> alteracoes = new ArrayList<>();

        Cliente cliente = cliente(form);
        if (!beneficio.getCliente().equals(cliente)) {
            alteracoes.add("cliente de '" + beneficio.getCliente().getNome() + "' para '" + cliente.getNome() + "'");
            beneficio.setCliente(cliente);
        }
        if (!beneficio.getMes().equals(form.getCompetencia())) {
            alteracoes.add("mês de " + Textos.mes(beneficio.getMes()) + " para " + Textos.mes(form.getCompetencia()));
            beneficio.setMes(form.getCompetencia());
        }
        if (!beneficio.getTipoServico().getId().equals(form.getTipoServicoId())) {
            TipoServico tipo = tipo(form.getTipoServicoId(), beneficio.getTipoServico().getId());
            alteracoes.add("benefício de '" + beneficio.getTipoServico().getNome() + "' para '" + tipo.getNome() + "'");
            beneficio.setTipoServico(tipo);
        }
        Long responsavelAtual = beneficio.getResponsavel() == null ? null : beneficio.getResponsavel().getId();
        if (!Objects.equals(responsavelAtual, form.getResponsavelId())) {
            Responsavel responsavel = responsavel(form.getResponsavelId(), responsavelAtual);
            alteracoes.add("responsável de " + textoResponsavel(beneficio.getResponsavel()) + " para "
                    + textoResponsavel(responsavel));
            beneficio.setResponsavel(responsavel);
        }
        if (!alteracoes.isEmpty()) {
            auditoriaService.registrar(AcaoAuditoria.ALTERACAO, ENTIDADE, beneficio.getId(),
                    descricao(beneficio) + " alterado: " + String.join(", ", alteracoes) + ".");
        }
        return beneficio;
    }

    /** Apaga o lançamento feito por engano ou em duplicidade; os dados e o motivo ficam na auditoria. */
    @Transactional
    public BeneficioConcedido excluir(Long id, String motivo) {
        BeneficioConcedido beneficio = buscar(id);
        String motivoValidado = MotivoCancelamento.validar(motivo, "da exclusão");
        String descricao = descricao(beneficio) + " excluído. Motivo: " + motivoValidado;
        beneficioRepository.delete(beneficio);
        auditoriaService.registrar(AcaoAuditoria.EXCLUSAO, ENTIDADE, id, descricao);
        return beneficio;
    }

    private Cliente cliente(BeneficioConcedidoForm form) {
        return clienteService.obterOuCadastrar(form.getClienteId(), form.getNomeCliente(), form.getCpf(), hoje(),
                ORIGEM, CAMPO_NOME, CAMPO_CPF);
    }

    /** Tipo ativo, ou o tipo que o registro já usa, mesmo que tenha sido desativado. */
    private TipoServico tipo(Long id, Long idAtual) {
        TipoServico tipo = tipoServicoService.buscar(id);
        if (!tipo.isAtivo() && !Objects.equals(tipo.getId(), idAtual)) {
            throw new RegraNegocioException("tipoServicoId",
                    "O benefício '" + tipo.getNome() + "' está inativo e não pode ser usado em novos registros.");
        }
        return tipo;
    }

    /** Responsável ativo, o que o registro já usa, ou nenhum. */
    private Responsavel responsavel(Long id, Long idAtual) {
        if (id == null) {
            return null;
        }
        Responsavel responsavel = responsavelService.buscar(id);
        if (!responsavel.isAtivo() && !Objects.equals(responsavel.getId(), idAtual)) {
            throw new RegraNegocioException("responsavelId",
                    "O responsável '" + responsavel.getNome() + "' está inativo e não pode ser usado em novos registros.");
        }
        return responsavel;
    }

    private static String descricao(BeneficioConcedido beneficio) {
        return "Benefício '" + beneficio.getTipoServico().getNome() + "' de '" + beneficio.getCliente().getNome()
                + "', responsável " + textoResponsavel(beneficio.getResponsavel()) + ", em "
                + Textos.mes(beneficio.getMes());
    }

    private static String textoResponsavel(Responsavel responsavel) {
        return responsavel == null ? "nenhum" : "'" + responsavel.getNome() + "'";
    }
}
