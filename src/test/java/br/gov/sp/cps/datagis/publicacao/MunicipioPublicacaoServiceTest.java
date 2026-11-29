package br.gov.sp.cps.datagis.publicacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.gov.sp.cps.datagis.config.OperacaoEmAndamentoException;
import br.gov.sp.cps.datagis.gold.GoldPublicacaoService;
import br.gov.sp.cps.datagis.gold.GoldPublicacaoService.StatusGoldConsolidado;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class MunicipioPublicacaoServiceTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final GoldPublicacaoService goldPublicacaoService = mock(GoldPublicacaoService.class);
    private final ProgressoLimpezaGoldRegistry progressoRegistry = new ProgressoLimpezaGoldRegistry();
    private final MunicipioPublicacaoService service =
            new MunicipioPublicacaoService(jdbcTemplate, goldPublicacaoService, progressoRegistry);

    @Test
    @SuppressWarnings("unchecked")
    void listarMunicipiosMapeiaIncluidoEExcluidoCorretamente() throws SQLException {
        service.listarMunicipios();

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), mapperCaptor.capture());

        assertThat(sqlCaptor.getValue())
                .contains("FROM silver.municipio m")
                .contains("LEFT JOIN silver.imovel_rural ir ON ir.municipio_id = m.id")
                .contains("LEFT JOIN controle.municipio_publicacao mp ON mp.municipio_id = m.id")
                .contains("NVL(mp.incluir_publicacao, 1)");

        ResultSet incluido = mock(ResultSet.class);
        when(incluido.getLong("cod_ibge")).thenReturn(4106902L);
        when(incluido.getString("nome")).thenReturn("Curitiba");
        when(incluido.getLong("qtd_imoveis")).thenReturn(112L);
        when(incluido.getInt("incluir_publicacao")).thenReturn(1);
        var respostaIncluido = (MunicipioPublicacaoService.MunicipioPublicacaoResponse)
                mapperCaptor.getValue().mapRow(incluido, 0);
        assertThat(respostaIncluido.codIbge()).isEqualTo(4106902L);
        assertThat(respostaIncluido.nome()).isEqualTo("Curitiba");
        assertThat(respostaIncluido.qtdImoveis()).isEqualTo(112L);
        assertThat(respostaIncluido.incluirPublicacao()).isTrue();

        ResultSet excluido = mock(ResultSet.class);
        when(excluido.getLong("cod_ibge")).thenReturn(4115200L);
        when(excluido.getString("nome")).thenReturn("Maringa");
        when(excluido.getLong("qtd_imoveis")).thenReturn(1848L);
        when(excluido.getInt("incluir_publicacao")).thenReturn(0);
        var respostaExcluido = (MunicipioPublicacaoService.MunicipioPublicacaoResponse)
                mapperCaptor.getValue().mapRow(excluido, 1);
        assertThat(respostaExcluido.codIbge()).isEqualTo(4115200L);
        assertThat(respostaExcluido.nome()).isEqualTo("Maringa");
        assertThat(respostaExcluido.qtdImoveis()).isEqualTo(1848L);
        assertThat(respostaExcluido.incluirPublicacao()).isFalse();
    }

    @Test
    void salvarSelecaoLimpaTudoEInsereUmaLinhaPorMunicipio() {
        service.salvarSelecao(List.of(
                new MunicipioPublicacaoRequest(4106902L, true),
                new MunicipioPublicacaoRequest(4115200L, false)));

        InOrder ordem = inOrder(jdbcTemplate);
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM controle.municipio_publicacao"));
        ordem.verify(jdbcTemplate).update(
                argThat(sql -> sql != null && sql.contains("INSERT INTO controle.municipio_publicacao")),
                eq(1), eq(4106902L));
        ordem.verify(jdbcTemplate).update(
                argThat(sql -> sql != null && sql.contains("INSERT INTO controle.municipio_publicacao")),
                eq(0), eq(4115200L));
    }

    @Test
    void salvarSelecaoRecusaListaVaziaOuNula() {
        assertThatThrownBy(() -> service.salvarSelecao(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.salvarSelecao(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void salvarSelecaoRecusaItemSemCodIbge() {
        assertThatThrownBy(() -> service.salvarSelecao(List.of(new MunicipioPublicacaoRequest(null, true))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limparGoldApagaAsTabelasDeDadoNaOrdemDeFkESemMexerNosCatalogosEReportaProgresso() {
        when(goldPublicacaoService.obterStatusConsolidado())
                .thenReturn(new StatusGoldConsolidado(false, null, List.of()));
        when(jdbcTemplate.update(any(String.class))).thenReturn(3);

        service.validarPodeLimparGold();
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());
        service.limparGoldAssincrono();

        var progresso = progressoRegistry.obter().orElseThrow();
        assertThat(progresso.fase()).isEqualTo(FaseLimpezaGold.CONCLUIDO);
        assertThat(progresso.tabelasProcessadas()).isEqualTo(11);
        assertThat(progresso.totalTabelas()).isEqualTo(11);
        Map<String, Integer> porTabela = progresso.linhasPorTabela();
        assertThat(porTabela).hasSize(11);
        assertThat(porTabela.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(3 * 11);
        assertThat(porTabela.get("gold.sobreposicao_publicada")).isEqualTo(3);
        assertThat(porTabela.get("gold.desmatamento_otimizado")).isEqualTo(3);
        InOrder ordem = inOrder(jdbcTemplate);
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.sobreposicao_publicada"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.indicador_resultado"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.indicador_versao_fonte"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.imovel_publicado"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.indicador_versao"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.feature_publicada"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.publicacao_camada_mapa_erro"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.publicacao_camada_mapa"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.publicacao_indicadores_erro"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.publicacao_indicadores"));
        ordem.verify(jdbcTemplate).update(eq("DELETE FROM gold.desmatamento_otimizado"));
        ordem.verify(jdbcTemplate).update(argThat((String sql) -> sql != null
                && sql.contains("UPDATE controle.lote_ingestao SET status = 'PROMOVIDO_SILVER'")));

        verify(jdbcTemplate, never()).update(eq("DELETE FROM gold.mapa_camada"));
        verify(jdbcTemplate, never()).update(eq("DELETE FROM gold.regra_calculo"));
        verify(jdbcTemplate, never()).update(eq("DELETE FROM gold.tipo_indicador"));
    }

    @Test
    void limparGoldRecusaSeJaHaPublicacaoEmAndamentoENaoApagaNada() {
        when(goldPublicacaoService.obterStatusConsolidado())
                .thenReturn(new StatusGoldConsolidado(true, null, List.of()));

        assertThatThrownBy(service::validarPodeLimparGold).isInstanceOf(OperacaoEmAndamentoException.class);

        verify(jdbcTemplate, never()).update(any(String.class));
    }

    @Test
    void limparGoldAssincronoRegistraErroNoProgressoSeUmaTabelaFalhar() {
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());
        when(jdbcTemplate.update(eq("DELETE FROM gold.sobreposicao_publicada"))).thenReturn(5);
        when(jdbcTemplate.update(eq("DELETE FROM gold.indicador_resultado")))
                .thenThrow(new RuntimeException("Oracle fora do ar"));

        assertThatThrownBy(service::limparGoldAssincrono).isInstanceOf(RuntimeException.class);

        var progresso = progressoRegistry.obter().orElseThrow();
        assertThat(progresso.fase()).isEqualTo(FaseLimpezaGold.ERRO);
        assertThat(progresso.mensagemErro()).isEqualTo("Oracle fora do ar");
    }
}
