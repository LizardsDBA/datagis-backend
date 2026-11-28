package br.gov.sp.cps.datagis.publicacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoRequest;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MunicipioPublicacaoControllerTest {

    private final MunicipioPublicacaoService service = mock(MunicipioPublicacaoService.class);
    private final MunicipioPublicacaoController controller = new MunicipioPublicacaoController(service);

    @Test
    void listarMunicipiosDelegaParaOServico() {
        List<MunicipioPublicacaoResponse> resposta = List.of(
                new MunicipioPublicacaoResponse(4106902L, "Curitiba", 112L, true));
        when(service.listarMunicipios()).thenReturn(resposta);

        assertThat(controller.listarMunicipios()).isSameAs(resposta);
    }

    @Test
    void salvarSelecaoDelegaParaOServicoEDevolve204() {
        List<MunicipioPublicacaoRequest> selecao = List.of(new MunicipioPublicacaoRequest(4106902L, false));

        var resposta = controller.salvarSelecao(selecao);

        verify(service).salvarSelecao(selecao);
        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void limparGoldDevolveQuantasLinhasForamRemovidas() {
        when(service.limparGold()).thenReturn(42);

        assertThat(controller.limparGold().linhasRemovidas()).isEqualTo(42);
    }
}
