package br.gov.sp.cps.datagis.config;

import br.gov.sp.cps.datagis.seguranca.TokenAcessoExternoFilter;
import br.gov.sp.cps.datagis.seguranca.TokenAcessoService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Cadeia de seguranca separada para a API externa ({@code /api/externo/**} -
 * "disponibilizar os dados da Gold pra fora"): autentica por {@code ?token=} na query
 * string, nunca por JWT do Keycloak (quem consome de fora nao tem conta no Keycloak).
 *
 * <p>Sem CSRF e sem sessao, mesmo motivo da cadeia principal: cada requisicao se
 * autentica sozinha, nao ha cookie de sessao pra proteger.
 */
@Configuration
public class SecurityConfigExterno {

    /**
     * {@code @Order(1)} precisa estar no METODO {@code @Bean}, nao na classe
     * {@code @Configuration} - achado ao vivo (2026-12-01): com o {@code @Order} na
     * classe, o Spring Security ainda tratava a cadeia principal (sem {@code @Order},
     * {@link SecurityConfig}, {@code anyRequest()}) como "primeira", e a aplicacao nem
     * subia (UnreachableFilterChainException: "will never get invoked"). A ordem que o
     * Spring Security realmente usa pra decidir qual {@code SecurityFilterChain} tentar
     * primeiro vem do {@code @Order} do bean em si, nao da ordem de processamento da
     * classe de configuracao.
     *
     * <p>{@code securityMatcher("/api/externo/**")} restringe esta cadeia so a essas
     * rotas - qualquer outra nunca passa por aqui, cai direto na principal (que continua
     * sem {@code @Order}, ou seja, prioridade mais baixa = avaliada por ultimo).
     */
    @Bean
    @Order(1)
    SecurityFilterChain filterChainExterno(HttpSecurity http, TokenAcessoService tokens) throws Exception {
        http.securityMatcher("/api/externo/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sessao -> sessao.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new TokenAcessoExternoFilter(tokens), UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth.anyRequest().authenticated());
        return http.build();
    }
}
