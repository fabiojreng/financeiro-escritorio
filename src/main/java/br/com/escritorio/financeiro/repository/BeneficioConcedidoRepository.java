package br.com.escritorio.financeiro.repository;

import br.com.escritorio.financeiro.domain.BeneficioConcedido;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BeneficioConcedidoRepository extends JpaRepository<BeneficioConcedido, Long> {

    @Query("""
            select b from BeneficioConcedido b
              join fetch b.cliente
              join fetch b.tipoServico
              left join fetch b.responsavel
            where b.id = :id
            """)
    Optional<BeneficioConcedido> findComDetalhesById(@Param("id") Long id);

    long countByCompetencia(LocalDate competencia);

    List<BeneficioConcedido> findByClienteIdOrderByCompetenciaAscIdAsc(Long clienteId);

    /**
     * Benefícios concedidos no mês, do cliente em ordem alfabética. O filtro da primeira parcela
     * é aplicado depois, porque depende das outras concessões do mesmo cliente e benefício.
     *
     * @param padraoCliente padrão LIKE já em minúsculas e sem acentos
     * @param padraoCpf     padrão LIKE só com dígitos, ou vazio para não filtrar por CPF
     */
    @Query("""
            select b from BeneficioConcedido b
              join fetch b.cliente c
              join fetch b.tipoServico t
              left join fetch b.responsavel r
            where b.competencia = :competencia
              and (lower(unaccent(c.nome)) like :padraoCliente
                   or (:padraoCpf <> '' and c.cpf like :padraoCpf))
              and (:tipoServicoId is null or t.id = :tipoServicoId)
              and (:responsavelId is null or r.id = :responsavelId)
            order by lower(c.nome), b.id
            """)
    List<BeneficioConcedido> pesquisar(@Param("competencia") LocalDate competencia,
                                       @Param("padraoCliente") String padraoCliente,
                                       @Param("padraoCpf") String padraoCpf,
                                       @Param("tipoServicoId") Long tipoServicoId,
                                       @Param("responsavelId") Long responsavelId);

    /**
     * Concessões desses clientes e tipos, da mais antiga para a mais nova. A consulta cruza as
     * duas listas; o par cliente/tipo que não existe é ignorado na hora de ancorar.
     */
    @Query("""
            select b from BeneficioConcedido b
              join fetch b.cliente c
              join fetch b.tipoServico t
            where c.id in :clientes
              and t.id in :tipos
            order by b.competencia, b.id
            """)
    List<BeneficioConcedido> dosClientesETipos(@Param("clientes") Collection<Long> clientes,
                                               @Param("tipos") Collection<Long> tipos);
}
