package br.gov.sp.cps.datagis.seguranca;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Autenticacao da API externa ("disponibilizar os dados da Gold pra fora"):
 * o consumidor manda {@code ?token=...} na query string, nunca um JWT do Keycloak - quem
 * integra de fora (ex.: planilha, script simples de um banco parceiro) nao tem como
 * autenticar no Keycloak. O token nao expira (decisao do time, 2026-11-30): so para de
 * funcionar se o usuario revogar ou o administrador desligar a liberacao.
 *
 * <p>So existe nesta cadeia ({@code /api/externo/**}, ver {@code SecurityConfigExterno}),
 * separada da cadeia principal (JWT via {@code SecurityConfig}) - os dois mecanismos de
 * autenticacao nunca se misturam na mesma rota.
 *
 * <p>Parametro de query e nao cabecalho porque foi pedido assim (precisa funcionar de
 * ferramentas simples que so montam uma URL) - como contrapartida, o valor pode parar em
 * log de acesso do proxy/servidor e em historico de navegador; por isso o endpoint e
 * documentado como "so GET, so para servidor-a-servidor", nunca pra embutir num link
 * clicado por pessoa.
 */
public class TokenAcessoExternoFilter extends OncePerRequestFilter {

    private final TokenAcessoService tokens;

    public TokenAcessoExternoFilter(TokenAcessoService tokens) {
        this.tokens = tokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<String> usuarioId = tokens.usuarioDoToken(request.getParameter("token"));
        if (usuarioId.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"erro\":\"Token de acesso ausente ou invalido\"}");
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuarioId.get(), null, List.of()));
        chain.doFilter(request, response);
    }
}
