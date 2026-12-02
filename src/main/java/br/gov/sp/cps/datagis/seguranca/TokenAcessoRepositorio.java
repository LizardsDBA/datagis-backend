package br.gov.sp.cps.datagis.seguranca;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Acesso a {@code controle.token_acesso_usuario} (V090/V094): se o administrador liberou
 * a criacao de token de acesso para o usuario, e o hash do token de verdade que o usuario
 * gerou (nunca o valor em claro - ver {@link TokenAcessoService#gerar}). Sem linha = nao
 * liberado; {@code token_hash} nulo = liberado mas ainda sem gerar.
 */
@Repository
public class TokenAcessoRepositorio {

    private final JdbcTemplate jdbc;

    public TokenAcessoRepositorio(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean habilitado(String usuarioId) {
        List<Integer> valores = jdbc.queryForList(
                "SELECT habilitado FROM token_acesso_usuario WHERE usuario_id = ?", Integer.class, usuarioId);
        return !valores.isEmpty() && valores.get(0) == 1;
    }

    /**
     * Desligar tambem apaga o hash gravado (nunca so o {@code habilitado}): sem isso,
     * religar a capacidade meses depois reativaria sozinho um token antigo que o usuario
     * talvez nem lembre mais que existe - se precisar de novo, gera outro.
     */
    public void definir(String usuarioId, boolean habilitado, String alteradoPor) {
        int valor = habilitado ? 1 : 0;
        jdbc.update("""
                MERGE INTO token_acesso_usuario t
                USING (SELECT ? AS usuario_id FROM dual) n ON (t.usuario_id = n.usuario_id)
                WHEN MATCHED THEN UPDATE SET habilitado = ?, alterado_por = ?, data_alt = SYSTIMESTAMP,
                     token_hash = CASE WHEN ? = 0 THEN NULL ELSE token_hash END,
                     gerado_em = CASE WHEN ? = 0 THEN NULL ELSE gerado_em END
                WHEN NOT MATCHED THEN INSERT (usuario_id, habilitado, alterado_por) VALUES (n.usuario_id, ?, ?)
                """, usuarioId, valor, alteradoPor, valor, valor, valor, alteradoPor);
    }

    /** Se existe um token gerado (hash gravado) para o usuario - nunca o valor em si. */
    public boolean possuiToken(String usuarioId) {
        List<String> valores = jdbc.queryForList(
                "SELECT token_hash FROM token_acesso_usuario WHERE usuario_id = ?", String.class, usuarioId);
        return !valores.isEmpty() && valores.get(0) != null;
    }

    /** Substitui o hash gravado - gerar de novo invalida o token anterior na hora. */
    public void salvarHash(String usuarioId, String hash) {
        jdbc.update(
                "UPDATE token_acesso_usuario SET token_hash = ?, gerado_em = SYSTIMESTAMP WHERE usuario_id = ?",
                hash, usuarioId);
    }

    public void revogar(String usuarioId) {
        jdbc.update(
                "UPDATE token_acesso_usuario SET token_hash = NULL, gerado_em = NULL WHERE usuario_id = ?",
                usuarioId);
    }

    /**
     * Dono do hash, so se o token ainda estiver liberado - usado pelo filtro de
     * autenticacao da API externa a cada requisicao. So confere {@code habilitado} aqui
     * (nao se o usuario ainda e Administrador de verdade no Keycloak): esse invariante ja
     * e garantido no caminho de escrita ({@link TokenAcessoService#desligarSeNaoAdministrador},
     * chamado sempre que o administrador tira o perfil de alguem), evitando uma chamada ao
     * Keycloak a cada requisicao externa.
     */
    public Optional<String> usuarioDoHash(String hash) {
        List<String> valores = jdbc.queryForList(
                "SELECT usuario_id FROM token_acesso_usuario WHERE token_hash = ? AND habilitado = 1",
                String.class, hash);
        return valores.isEmpty() ? Optional.empty() : Optional.of(valores.get(0));
    }
}
