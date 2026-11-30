package br.gov.sp.cps.datagis.publicacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.gov.sp.cps.datagis.config.OperacaoEmAndamentoException;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoRequest;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MunicipioPublicacaoControllerTest {

    private final MunicipioPublicacaoService service = mock(MunicipioPublicacaoService.class);
    private final ProgressoLimpezaGoldRegistry progressoRegistry = new ProgressoLimpezaGoldRegistry();
    private final MunicipioPublicacaoController controller = new MunicipioPublicacaoController(service, progressoRegistry);

    @Test
    void listarMunicipiosDelegaParaOServico() {
        List<MunicipioPublicacaoResponse> resposta = List.of(
                new MunicipioPublicacaoResponse(4106902L, "Curitiba", 112L, true));
        when(service.listarMunicipios()).thenReturn(resposta);

        assertThat(controller.listarMunicipios()).isSameAs(resposta);
    }

    @Test
    void listarGeometriaMunicipiosDelegaParaOServico() {
        Map<String, Object> geoJson = Map.of("type", "FeatureCollection", "features", List.of());
        when(service.listarGeometriaMunicipios()).thenReturn(geoJson);

        assertThat(controller.listarGeometriaMunicipios()).isSameAs(geoJson);
    }

    @Test
    void salvarSelecaoDelegaParaOServicoEDevolve204() {
        List<MunicipioPublicacaoRequest> selecao = List.of(new MunicipioPublicacaoRequest(4106902L, false));

        var resposta = controller.salvarSelecao(selecao);

        verify(service).salvarSelecao(selecao);
        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void limparGoldValidaEDisparaAssincronoRespondendo202ComOProgressoRecemIniciado() {
        var resposta = controller.limparGold();

        verify(service).validarPodeLimparGold();
        verify(service).limparGoldAssincrono();
        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(resposta.getBody().totalTabelas()).isEqualTo(MunicipioPublicacaoService.quantidadeTabelasGold());
        assertThat(resposta.getBody().fase()).isEqualTo("INICIANDO");
    }

    @Test
    void limparGoldRecusaSeJaHaLimpezaEmAndamentoSemChamarOServico() {
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());
        progressoRegistry.atualizar("gold.sobreposicao_publicada", 1, Map.of("gold.sobreposicao_publicada", 3));

        assertThatThrownBy(controller::limparGold).isInstanceOf(OperacaoEmAndamentoException.class);

        verify(service, never()).validarPodeLimparGold();
        verify(service, never()).limparGoldAssincrono();
    }

    @Test
    void statusLimpezaGoldDevolveOcisoSemLimpezaNenhuma() {
        var status = controller.statusLimpezaGold();

        assertThat(status.fase()).isNull();
        assertThat(status.totalLinhasRemovidas()).isZero();
    }

    @Test
    void statusLimpezaGoldDevolveOProgressoAtualComPercentualELinhasPorTabela() {
        progressoRegistry.iniciar(2);
        progressoRegistry.atualizar("gold.sobreposicao_publicada", 1, Map.of("gold.sobreposicao_publicada", 10));

        var status = controller.statusLimpezaGold();

        assertThat(status.fase()).isEqualTo("APAGANDO");
        assertThat(status.tabelaAtual()).isEqualTo("gold.sobreposicao_publicada");
        assertThat(status.percentual()).isEqualTo(50);
        assertThat(status.linhasPorTabela()).containsEntry("gold.sobreposicao_publicada", 10);
        assertThat(status.totalLinhasRemovidas()).isEqualTo(10);
    }
}
