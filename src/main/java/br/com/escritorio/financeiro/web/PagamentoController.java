package br.com.escritorio.financeiro.web;

import br.com.escritorio.financeiro.domain.AcaoAuditoria;
import br.com.escritorio.financeiro.domain.PagamentoAgendado;
import br.com.escritorio.financeiro.domain.Permissao;
import br.com.escritorio.financeiro.domain.SituacaoHonorarioPagamento;
import br.com.escritorio.financeiro.domain.StatusPagamento;
import br.com.escritorio.financeiro.dto.AgendaPagamentos;
import br.com.escritorio.financeiro.dto.FiltroPagamentos;
import br.com.escritorio.financeiro.dto.HonorarioAberto;
import br.com.escritorio.financeiro.dto.PagamentoForm;
import br.com.escritorio.financeiro.dto.PeriodoPagamentos;
import br.com.escritorio.financeiro.dto.ValoresHonorario;
import br.com.escritorio.financeiro.security.Permissoes;
import br.com.escritorio.financeiro.service.AuditoriaService;
import br.com.escritorio.financeiro.service.ClienteService;
import br.com.escritorio.financeiro.service.FechamentoDespesaService;
import br.com.escritorio.financeiro.service.HonorarioService;
import br.com.escritorio.financeiro.service.PagamentoService;
import br.com.escritorio.financeiro.service.RegraNegocioException;
import br.com.escritorio.financeiro.service.ResponsavelService;
import br.com.escritorio.financeiro.service.TipoServicoService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Agenda de pagamentos da recepção (por dia, semana, mês ou período): a tela que substitui a folha de papel. */
@Controller
@RequestMapping("/agenda-pagamentos")
public class PagamentoController {

    private static final String VIEW_FORM = "pagamentos/form";
    private static final String ACAO_LANCAR_OUTRO = "novo";
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PagamentoService pagamentoService;
    private final ResponsavelService responsavelService;
    private final TipoServicoService tipoServicoService;
    private final AuditoriaService auditoriaService;
    private final ClienteService clienteService;
    private final FechamentoDespesaService fechamentoDespesaService;
    private final HonorarioService honorarioService;

    public PagamentoController(PagamentoService pagamentoService, ResponsavelService responsavelService,
                               TipoServicoService tipoServicoService, AuditoriaService auditoriaService,
                               ClienteService clienteService, FechamentoDespesaService fechamentoDespesaService,
                               HonorarioService honorarioService) {
        this.pagamentoService = pagamentoService;
        this.honorarioService = honorarioService;
        this.responsavelService = responsavelService;
        this.tipoServicoService = tipoServicoService;
        this.auditoriaService = auditoriaService;
        this.clienteService = clienteService;
        this.fechamentoDespesaService = fechamentoDespesaService;
    }

    @GetMapping
    public String agenda(@ModelAttribute("filtro") FiltroPagamentos filtro, BindingResult parametrosInvalidos,
                         HttpServletRequest request, Model model) {
        LocalDate hoje = pagamentoService.hoje();
        FiltrosDaAgenda.completar(filtro, hoje);
        AgendaPagamentos agenda = pagamentoService.agenda(filtro);
        model.addAttribute("valoresHonorario", honorarioService.valoresPorPagamento(agenda.pagamentos()));
        model.addAttribute("agenda", agenda);
        model.addAttribute("pendenciasDespesas", fechamentoDespesaService.pendencias());
        model.addAttribute("hoje", hoje);
        if (filtro.getPeriodo().isNavegavel()) {
            model.addAttribute("dataAnterior", filtro.deslocar(-1));
            model.addAttribute("dataSeguinte", filtro.deslocar(1));
        }
        model.addAttribute("periodos", PeriodoPagamentos.values());
        model.addAttribute("responsaveis", responsavelService.listar());
        model.addAttribute("tipos", tipoServicoService.listar());
        model.addAttribute("bancos", pagamentoService.bancos());
        model.addAttribute("statusPagamento", StatusPagamento.values());
        model.addAttribute("urlAtual", Retorno.urlAtual(request));
        model.addAttribute("tituloPeriodo", FiltrosDaAgenda.tituloPeriodo(filtro));
        String consulta = request.getQueryString();
        model.addAttribute("linkExcel", request.getRequestURI() + "/planilha.xlsx"
                + (consulta == null ? "" : "?" + consulta));
        return "pagamentos/lista";
    }

    @GetMapping("/planilha.xlsx")
    public ResponseEntity<byte[]> exportar(@ModelAttribute("filtro") FiltroPagamentos filtro,
                                           BindingResult parametrosInvalidos) {
        FiltrosDaAgenda.completar(filtro, pagamentoService.hoje());
        String periodo = FiltrosDaAgenda.tituloPeriodo(filtro);
        AgendaPagamentos agenda = pagamentoService.agenda(filtro);
        List<PagamentoAgendado> pagamentos = agenda.pagamentos();
        Map<Long, ValoresHonorario> valores = honorarioService.valoresPorPagamento(pagamentos);
        byte[] arquivo = AgendaPagamentosExcel.gerar(periodo, pagamentos, valores);
        int linhas = pagamentos.size();
        auditoriaService.registrar(AcaoAuditoria.EXPORTACAO, PagamentoService.ENTIDADE, null,
                "Agenda de pagamentos exportada em Excel (" + periodo + ", " + linhas
                        + (linhas == 1 ? " linha)." : " linhas)."));
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("agenda-pagamentos-" + filtro.getSufixoArquivo() + ".xlsx").build().toString())
                .cacheControl(CacheControl.noStore())
                .body(arquivo);
    }

    @GetMapping(value = "/honorario-aberto", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public HonorarioAberto.Lista honorarioAberto(@RequestParam Long clienteId, @RequestParam Long tipoServicoId,
                                                 @RequestParam(required = false) Long pagamentoId) {
        return honorarioService.emAberto(clienteId, tipoServicoId, pagamentoId);
    }

    @GetMapping("/novo")
    public String novo(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
                       @RequestParam(required = false) Long clienteId,
                       @RequestParam(required = false) Long tipoServicoId,
                       @RequestParam(required = false) String voltar, Model model) {
        return exibirFormulario(pagamentoService.novoFormulario(data, clienteId, tipoServicoId), voltar, model);
    }

    @PostMapping
    public String criar(@Valid @ModelAttribute("form") PagamentoForm form, BindingResult resultado,
                        @RequestParam(required = false) String acao,
                        @RequestParam(required = false) String voltar,
                        Authentication auth, Model model, RedirectAttributes redirect) {
        if (resultado.hasErrors()) {
            return exibirFormulario(form, voltar, model);
        }
        try {
            PagamentoAgendado pagamento = pagamentoService.criar(form, podeLancarHonorario(auth));
            return depoisDeSalvar(pagamento, "lançado", acao, voltar, redirect);
        } catch (RegraNegocioException e) {
            ErrosFormulario.rejeitar(resultado, e);
            return exibirFormulario(form, voltar, model);
        }
    }

    @GetMapping("/{id}/editar")
    public String editar(@PathVariable Long id, @RequestParam(required = false) String voltar, Model model) {
        return exibirFormulario(PagamentoForm.de(pagamentoService.buscar(id)), voltar, model);
    }

    @PostMapping("/{id}")
    public String atualizar(@PathVariable Long id, @Valid @ModelAttribute("form") PagamentoForm form,
                            BindingResult resultado, @RequestParam(required = false) String acao,
                            @RequestParam(required = false) String voltar,
                            Authentication auth, Model model, RedirectAttributes redirect) {
        pagamentoService.buscar(id);
        form.setId(id);
        if (resultado.hasErrors()) {
            return exibirFormulario(form, voltar, model);
        }
        try {
            PagamentoAgendado pagamento = pagamentoService.atualizar(id, form, podeLancarHonorario(auth));
            return depoisDeSalvar(pagamento, "atualizado", acao, voltar, redirect);
        } catch (RegraNegocioException e) {
            ErrosFormulario.rejeitar(resultado, e);
            return exibirFormulario(form, voltar, model);
        }
    }

    /**
     * Volta para a agenda (mantendo os filtros de origem, quando informados) ou, com "Salvar e lançar outro"
     * ({@code acao=novo}), abre um formulário em branco no mesmo dia para a recepção seguir lançando.
     */
    private static String depoisDeSalvar(PagamentoAgendado pagamento, String feito, String acao, String voltar,
                                         RedirectAttributes redirect) {
        String mensagem = "Pagamento de '" + pagamento.getCliente().getNome() + "' " + feito + ".";
        String voltarSeguro = Retorno.seguro(voltar, null);
        if (ACAO_LANCAR_OUTRO.equals(acao)) {
            redirect.addFlashAttribute("sucesso", mensagem + " Preencha o próximo pagamento.");
            redirect.addAttribute("data", pagamento.getDataRecebimento().toString());
            if (voltarSeguro != null) {
                redirect.addAttribute("voltar", voltarSeguro);
            }
            return "redirect:/agenda-pagamentos/novo";
        }
        redirect.addFlashAttribute("sucesso", mensagem);
        return "redirect:" + Retorno.seguro(voltar, "/agenda-pagamentos?data=" + pagamento.getDataRecebimento());
    }

    @PostMapping("/{id}/status")
    public String alterarStatus(@PathVariable Long id, @RequestParam StatusPagamento status,
                                @RequestParam(required = false) String voltar, RedirectAttributes redirect) {
        PagamentoAgendado pagamento = pagamentoService.alterarStatus(id, status);
        redirect.addFlashAttribute("sucesso", "\"Cliente recebeu?\" do pagamento de '" + pagamento.getCliente().getNome()
                + "' alterado para " + status.getRotulo() + ".");
        return "redirect:" + Retorno.seguro(voltar, "/agenda-pagamentos?data=" + pagamento.getDataRecebimento());
    }

    @PostMapping("/{id}/excluir")
    public String excluir(@PathVariable Long id, @RequestParam(required = false) String motivo,
                          @RequestParam(required = false) String voltar, RedirectAttributes redirect) {
        String voltarSeguro = Retorno.seguro(voltar, null);
        try {
            PagamentoAgendado pagamento = pagamentoService.excluir(id, motivo);
            redirect.addFlashAttribute("sucesso", "Pagamento de '" + pagamento.getCliente().getNome()
                    + "' excluído. O registro fica na auditoria.");
            return "redirect:" + Retorno.seguro(voltar, "/agenda-pagamentos?data=" + pagamento.getDataRecebimento());
        } catch (RegraNegocioException e) {
            redirect.addFlashAttribute("erro", e.getMessage());
            if (voltarSeguro != null) {
                redirect.addAttribute("voltar", voltarSeguro);
            }
            return "redirect:/agenda-pagamentos/" + id + "/editar";
        }
    }

    private String exibirFormulario(PagamentoForm form, String voltar, Model model) {
        Long tipoAtual = form.getTipoServicoId();
        List<Long> responsaveisAtuais = form.isNovo() ? List.of() : form.getResponsavelIds();
        String padraoVoltar = form.getDataRecebimento() != null
                ? "/agenda-pagamentos?data=" + form.getDataRecebimento()
                : "/agenda-pagamentos";
        model.addAttribute("voltar", Retorno.seguro(voltar, null));
        model.addAttribute("urlVoltar", Retorno.seguro(voltar, padraoVoltar));
        model.addAttribute("form", form);
        model.addAttribute("tipos", tipoServicoService.listarParaSelecao(tipoAtual));
        model.addAttribute("responsaveis", responsavelService.listarParaSelecao(responsaveisAtuais));
        model.addAttribute("statusPagamento", StatusPagamento.values());
        model.addAttribute("situacoesHonorario", SituacaoHonorarioPagamento.lancamentoSimples());
        if (form.getClienteId() != null) {
            model.addAttribute("clienteEscolhido", clienteService.buscar(form.getClienteId()));
        }
        List<HonorarioAberto> origens = form.getClienteId() != null && form.getTipoServicoId() != null
                ? honorarioService.emAberto(form.getClienteId(), form.getTipoServicoId(), form.getId()).origens()
                : List.of();
        boolean continuando = !origens.isEmpty() && !form.isHonorarioNovo();
        model.addAttribute("origensEmAberto", origens);
        model.addAttribute("continuandoHonorario", continuando);
        model.addAttribute("origemNegociada", continuando && origens.stream()
                .anyMatch(o -> o.negociado() && (origens.size() == 1 || o.id().equals(form.getHonorarioOrigemId()))));
        model.addAttribute("origemQuitada", continuando && origens.stream()
                .anyMatch(o -> o.quitado() && (origens.size() == 1 || o.id().equals(form.getHonorarioOrigemId()))));
        if (!form.isNovo()) {
            model.addAttribute("historico", auditoriaService.historico(PagamentoService.ENTIDADE, form.getId()));
            model.addAttribute("impedimentoExclusao",
                    pagamentoService.impedimentoParaExcluir(form.getId()).orElse(null));
            PagamentoAgendado atual = pagamentoService.buscar(form.getId());
            if (honorarioService.temNegociacaoAtiva(form.getId())) {
                model.addAttribute("honorarioNegociado", atual);
            } else if (atual.isContinuacao()
                    && honorarioService.temNegociacaoAtiva(atual.getHonorarioOrigem().getId())) {
                model.addAttribute("honorarioNegociado", atual.getHonorarioOrigem());
            }
        }
        return VIEW_FORM;
    }

    private static boolean podeLancarHonorario(Authentication auth) {
        return Permissoes.possui(auth, Permissao.HONORARIOS_EDITAR);
    }

}
