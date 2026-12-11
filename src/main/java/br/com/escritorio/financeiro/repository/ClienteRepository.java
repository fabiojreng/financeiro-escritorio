package br.com.escritorio.financeiro.repository;

import br.com.escritorio.financeiro.domain.Cliente;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClienteRepository extends JpaRepository<Cliente, Long> {

    Optional<Cliente> findByCpf(String cpf);

    /**
     * Outros clientes cujo nome é o deste com sobrenome a mais, ou o contrário.
     * A comparação fina (quantidade de palavras) fica em {@code NomesParecidos}.
     */
    @Query("""
            select c from Cliente c
            where exists (
                select 1 from Cliente b
                where b.id in :ids
                  and c.id <> b.id
                  and (lower(unaccent(c.nome)) = lower(unaccent(b.nome))
                    or lower(unaccent(c.nome)) like concat(lower(unaccent(b.nome)), ' %')
                    or lower(unaccent(b.nome)) like concat(lower(unaccent(c.nome)), ' %')))
            """)
    List<Cliente> nomesQueCompletam(@Param("ids") Collection<Long> ids);

    /**
     * @param padraoNome       padrão LIKE já em minúsculas e sem acentos
     * @param padraoCpf        padrão LIKE só com dígitos, ou vazio para não filtrar por CPF
     * @param padraoObservacao padrão LIKE já em minúsculas e sem acentos, ou vazio para não filtrar
     */
    @Query(value = """
            select * from cliente c
            where (lower(unaccent(c.nome)) like :padraoNome
                   or (:padraoCpf <> '' and c.cpf like :padraoCpf))
              and (:padraoObservacao = '' or lower(unaccent(c.observacoes)) like :padraoObservacao)
              and c.ativo in (:situacoes)
            order by lower(unaccent(c.nome)), c.id
            """,
            countQuery = """
            select count(*) from cliente c
            where (lower(unaccent(c.nome)) like :padraoNome
                   or (:padraoCpf <> '' and c.cpf like :padraoCpf))
              and (:padraoObservacao = '' or lower(unaccent(c.observacoes)) like :padraoObservacao)
              and c.ativo in (:situacoes)
            """,
            nativeQuery = true)
    Page<Cliente> pesquisar(@Param("padraoNome") String padraoNome,
                            @Param("padraoCpf") String padraoCpf,
                            @Param("padraoObservacao") String padraoObservacao,
                            @Param("situacoes") Collection<Boolean> situacoes,
                            Pageable pageable);
}
