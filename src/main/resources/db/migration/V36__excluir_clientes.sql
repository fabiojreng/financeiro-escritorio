-- Exclusão de clientes cadastrados por engano ou em duplicidade.
-- O registro é apagado; os dados e o motivo ficam na auditoria.
insert into perfil_permissao (perfil_id, permissao)
select p.id, 'CLIENTES_EXCLUIR'
from perfil p
where p.nome in ('Administrador', 'Operador')
  and not exists (
      select 1 from perfil_permissao existente
      where existente.perfil_id = p.id and existente.permissao = 'CLIENTES_EXCLUIR');
