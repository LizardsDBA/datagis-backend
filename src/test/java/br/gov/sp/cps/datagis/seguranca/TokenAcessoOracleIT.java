package br.gov.sp.cps.datagis.seguranca;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Oracle local real (V090 aplicada). Cada teste faz rollback. */
@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.quartz.auto-startup=false",
        "spring.batch.job.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "DATAGIS_ORACLE_IT", matches = "true")
@Transactional
class TokenAcessoOracleIT {

    private static final String USUARIO = "uuid-teste-token-acesso";

    @Autowired private TokenAcessoRepositorio tokens;

    @Test
    void semLinhaNaoEstaLiberado() {
        assertThat(tokens.habilitado(USUARIO)).isFalse();
    }

    @Test
    void liberaEBloqueiaNaMesmaLinha() {
        tokens.definir(USUARIO, true, "admin");
        assertThat(tokens.habilitado(USUARIO)).isTrue();

        tokens.definir(USUARIO, false, "admin");
        assertThat(tokens.habilitado(USUARIO)).isFalse();
    }

    @Test
    void salvarHashEBuscarPorHashVaiEVolta() {
        tokens.definir(USUARIO, true, "admin");
        assertThat(tokens.possuiToken(USUARIO)).isFalse();

        tokens.salvarHash(USUARIO, "hash-de-teste");

        assertThat(tokens.possuiToken(USUARIO)).isTrue();
        assertThat(tokens.usuarioDoHash("hash-de-teste")).contains(USUARIO);
        assertThat(tokens.usuarioDoHash("outro-hash")).isEmpty();
    }

    @Test
    void semLiberacaoOHashNaoVale() {
        tokens.definir(USUARIO, true, "admin");
        tokens.salvarHash(USUARIO, "hash-de-teste");
        tokens.definir(USUARIO, false, "admin");

        assertThat(tokens.usuarioDoHash("hash-de-teste")).isEmpty();
    }

    @Test
    void desligarApagaOHashGravado() {
        tokens.definir(USUARIO, true, "admin");
        tokens.salvarHash(USUARIO, "hash-de-teste");

        tokens.definir(USUARIO, false, "admin");
        tokens.definir(USUARIO, true, "admin");

        assertThat(tokens.possuiToken(USUARIO)).isFalse();
        assertThat(tokens.usuarioDoHash("hash-de-teste")).isEmpty();
    }

    @Test
    void revogarApagaOHash() {
        tokens.definir(USUARIO, true, "admin");
        tokens.salvarHash(USUARIO, "hash-de-teste");

        tokens.revogar(USUARIO);

        assertThat(tokens.possuiToken(USUARIO)).isFalse();
        assertThat(tokens.habilitado(USUARIO)).isTrue();
    }
}
