package br.gov.sp.cps.datagis.config;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.gov.sp.cps.datagis.externo.ApiExternaController;
import br.gov.sp.cps.datagis.externo.ApiExternaImovelService;
import br.gov.sp.cps.datagis.gold.ConsultaIndicadoresService;
import br.gov.sp.cps.datagis.seguranca.TokenAcessoService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Autenticacao da API externa ({@code /api/externo/**}), cadeia separada da matriz
 * principal (ver {@code MatrizAcessoTest}, que exclui este pacote do scan). Confere so o
 * essencial: sem token = 401, token invalido = 401, token valido = passa.
 */
@WebMvcTest(controllers = ApiExternaController.class)
@Import(SecurityConfigExterno.class)
class ApiExternaSegurancaTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private TokenAcessoService tokens;
    @MockitoBean private ApiExternaImovelService imoveis;
    @MockitoBean private ConsultaIndicadoresService indicadores;

    @Test
    void semTokenDevolve401() throws Exception {
        mvc.perform(get("/api/externo/v1/municipios")).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenInvalidoDevolve401() throws Exception {
        when(tokens.usuarioDoToken("invalido")).thenReturn(Optional.empty());

        mvc.perform(get("/api/externo/v1/municipios").param("token", "invalido"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenValidoPassa() throws Exception {
        when(tokens.usuarioDoToken("valido")).thenReturn(Optional.of("usuario-1"));
        when(indicadores.listarPorMunicipio()).thenReturn(List.of());

        mvc.perform(get("/api/externo/v1/municipios").param("token", "valido"))
                .andExpect(status().isOk());
    }

    @Test
    void tokenValidoTambemLiberaAListagemDeImoveis() throws Exception {
        when(tokens.usuarioDoToken("valido")).thenReturn(Optional.of("usuario-1"));
        when(imoveis.listar(null, null, null)).thenReturn(
                new ApiExternaImovelService.PaginaImoveisExternoResponse(List.of(), 0, 50, 0L));

        mvc.perform(get("/api/externo/v1/imoveis").param("token", "valido"))
                .andExpect(status().isOk());
    }
}
