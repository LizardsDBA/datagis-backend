package br.gov.sp.cps.datagis.externo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.gov.sp.cps.datagis.externo.ApiExternaImovelService.ImovelExternoResponse;
import br.gov.sp.cps.datagis.externo.ApiExternaImovelService.PaginaImoveisExternoResponse;
import br.gov.sp.cps.datagis.gold.ConsultaIndicadoresService;
import br.gov.sp.cps.datagis.gold.ConsultaMunicipioResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ApiExternaControllerTest {

    private final ApiExternaImovelService imoveis = mock(ApiExternaImovelService.class);
    private final ConsultaIndicadoresService indicadores = mock(ConsultaIndicadoresService.class);
    private final ApiExternaController controller = new ApiExternaController(imoveis, indicadores);

    @Test
    void buscarImovelDevolve200ComOImovelQuandoAcha() {
        ImovelExternoResponse imovel = new ImovelExternoResponse(
                "PR-123", 1L, 4106902L, "Curitiba", 10.0, "POLYGON((0 0))",
                20.0, 18.0, 0.0, 90.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, List.of());
        when(imoveis.buscarPorCodigo("PR-123")).thenReturn(Optional.of(imovel));

        var resposta = controller.buscarImovel("PR-123");

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resposta.getBody()).isSameAs(imovel);
    }

    @Test
    void buscarImovelDevolve404QuandoNaoAcha() {
        when(imoveis.buscarPorCodigo("PR-999")).thenReturn(Optional.empty());

        var resposta = controller.buscarImovel("PR-999");

        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resposta.getBody()).isNull();
    }

    @Test
    void listarImoveisDelegaParaOServicoComOsParametros() {
        var pagina = new PaginaImoveisExternoResponse(List.of(), 1, 100, 0L);
        when(imoveis.listar(4106902L, 1, 100)).thenReturn(pagina);

        var resposta = controller.listarImoveis(4106902L, 1, 100);

        assertThat(resposta).isSameAs(pagina);
    }

    @Test
    void listarMunicipiosDelegaParaOConsultaIndicadoresService() {
        List<ConsultaMunicipioResponse> lista = List.of();
        when(indicadores.listarPorMunicipio()).thenReturn(lista);

        assertThat(controller.listarMunicipios()).isSameAs(lista);
        verify(indicadores).listarPorMunicipio();
    }
}
