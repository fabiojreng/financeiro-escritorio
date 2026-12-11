package br.com.escritorio.financeiro.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/** Benefício já concedido a um cliente, lançado no mês da concessão. */
@Entity
@Table(name = "beneficio_concedido")
public class BeneficioConcedido extends EntidadeBase {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cliente_id", nullable = false)
    private Cliente cliente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tipo_servico_id", nullable = false)
    private TipoServico tipoServico;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsavel_id")
    private Responsavel responsavel;

    /** Primeiro dia do mês em que o benefício foi concedido. */
    @Column(nullable = false)
    private LocalDate competencia;

    /** Preenchido na consulta: pagamento mais antigo deste cliente, ou nulo se não houver. */
    @Transient
    private PrimeiraParcela primeiraParcela;

    /** Preenchido na consulta: todos os pagamentos deste cliente, em qualquer data e benefício. */
    @Transient
    private List<PrimeiraParcela> pagamentos = List.of();

    /** Responsáveis dos pagamentos deste cliente, quando a ficha do benefício não tem o seu. */
    @Transient
    private List<Long> responsaveisAgendaIds = List.of();

    @Transient
    private List<String> responsaveisAgenda = List.of();

    protected BeneficioConcedido() {
    }

    public BeneficioConcedido(Cliente cliente, TipoServico tipoServico, Responsavel responsavel, YearMonth competencia) {
        this.cliente = cliente;
        this.tipoServico = tipoServico;
        this.responsavel = responsavel;
        this.competencia = competencia.atDay(1);
    }

    public Cliente getCliente() {
        return cliente;
    }

    public void setCliente(Cliente cliente) {
        this.cliente = cliente;
    }

    public TipoServico getTipoServico() {
        return tipoServico;
    }

    public void setTipoServico(TipoServico tipoServico) {
        this.tipoServico = tipoServico;
    }

    public Responsavel getResponsavel() {
        return responsavel;
    }

    public void setResponsavel(Responsavel responsavel) {
        this.responsavel = responsavel;
    }

    public LocalDate getCompetencia() {
        return competencia;
    }

    public YearMonth getMes() {
        return YearMonth.from(competencia);
    }

    public void setMes(YearMonth mes) {
        this.competencia = mes.atDay(1);
    }

    public PrimeiraParcela getPrimeiraParcela() {
        return primeiraParcela;
    }

    public void setPrimeiraParcela(PrimeiraParcela primeiraParcela) {
        this.primeiraParcela = primeiraParcela;
    }

    public List<PrimeiraParcela> getPagamentos() {
        return pagamentos;
    }

    public void setPagamentos(List<PrimeiraParcela> pagamentos) {
        this.pagamentos = pagamentos == null ? List.of() : List.copyOf(pagamentos);
    }

    public void setResponsaveisDaAgenda(List<Long> ids, List<String> nomes) {
        this.responsaveisAgendaIds = ids == null ? List.of() : List.copyOf(ids);
        this.responsaveisAgenda = nomes == null ? List.of() : List.copyOf(nomes);
    }

    /**
     * Nome da ficha do benefício. Se ela não tiver responsável, usa os da agenda de pagamentos.
     */
    public String getResponsavelExibido() {
        if (responsavel != null && responsavel.getNome() != null && !responsavel.getNome().isBlank()) {
            return responsavel.getNome();
        }
        if (responsaveisAgenda.isEmpty()) {
            return null;
        }
        return String.join(", ", responsaveisAgenda);
    }

    /** O responsável está na ficha do benefício ou em algum pagamento deste cliente. */
    public boolean temResponsavel(Long responsavelId) {
        if (responsavel != null && responsavelId.equals(responsavel.getId())) {
            return true;
        }
        return responsaveisAgendaIds.contains(responsavelId);
    }

    /** Já existe pagamento na agenda, agendado ou recebido. */
    public boolean isComPagamento() {
        return primeiraParcela != null || (pagamentos != null && !pagamentos.isEmpty());
    }

    /** Algum pagamento deste cliente já foi recebido. */
    public boolean isRecebeu() {
        if (pagamentos != null && !pagamentos.isEmpty()) {
            return pagamentos.stream().anyMatch(PrimeiraParcela::isRecebeu);
        }
        return primeiraParcela != null && primeiraParcela.isRecebeu();
    }

    /** Entrou na agenda e nenhum pagamento foi recebido ainda. */
    public boolean isNaAgenda() {
        return isComPagamento() && !isRecebeu();
    }
}
