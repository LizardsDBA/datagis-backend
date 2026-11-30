package br.gov.sp.cps.datagis.publicacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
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
    @SuppressWarnings("unchecked")
    void listarGeometriaMunicipiosLeDaSilverNuncaDaGoldEConverteWktParaGeoJson() throws SQLException {
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbcTemplate.query(sqlCaptor.capture(), mapperCaptor.capture())).thenReturn(List.of());

        var resultado = service.listarGeometriaMunicipios();

        assertThat(sqlCaptor.getValue())
                .contains("FROM silver.municipio")
                .contains("SDO_UTIL.TO_WKTGEOMETRY(geometria)")
                .doesNotContain("gold.");
        assertThat(resultado.get("type")).isEqualTo("FeatureCollection");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("cod_ibge")).thenReturn(4106902L);
        when(rs.getString("nome")).thenReturn("Curitiba");
        when(rs.getString("wkt")).thenReturn("POLYGON((-49.3 -25.5, -49.2 -25.5, -49.2 -25.4, -49.3 -25.5))");

        var feature = (Map<String, Object>) mapperCaptor.getValue().mapRow(rs, 0);
        assertThat(feature.get("type")).isEqualTo("Feature");
        var propriedades = (Map<String, Object>) feature.get("properties");
        assertThat(propriedades.get("COD_NATURAL")).isEqualTo("4106902");
        assertThat(propriedades.get("ROTULO")).isEqualTo("Curitiba");
        var geometria = (Map<String, Object>) feature.get("geometry");
        assertThat(geometria.get("type")).isEqualTo("Polygon");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarGeometriaMunicipiosFalhaClaraSeWktVierInvalidoDaSilver() throws SQLException {
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbcTemplate.query(any(String.class), mapperCaptor.capture())).thenReturn(List.of());
        service.listarGeometriaMunicipios();

        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("cod_ibge")).thenReturn(4106902L);
        when(rs.getString("wkt")).thenReturn("isso nao e wkt");

        assertThatThrownBy(() -> mapperCaptor.getValue().mapRow(rs, 0)).isInstanceOf(IllegalStateException.class);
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

    /** Sem FK nenhuma apontando pras 11 tabelas - simplifica o teste principal abaixo. */
    @SuppressWarnings("unchecked")
    private void semConstraintsParaDesligar() {
        when(jdbcTemplate.query(any(String.class), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
    }

    @Test
    void limparGoldTruncaAsTabelasDeDadoNaOrdemESemMexerNosCatalogosEReportaProgresso() {
        when(goldPublicacaoService.obterStatusConsolidado())
                .thenReturn(new StatusGoldConsolidado(false, null, List.of()));
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class))).thenReturn(3);
        semConstraintsParaDesligar();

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
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.sobreposicao_publicada"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.indicador_resultado"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.indicador_versao_fonte"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.imovel_publicado"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.indicador_versao"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.feature_publicada"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.publicacao_camada_mapa_erro"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.publicacao_camada_mapa"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.publicacao_indicadores_erro"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.publicacao_indicadores"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.desmatamento_otimizado"));
        ordem.verify(jdbcTemplate).update(argThat((String sql) -> sql != null
                && sql.contains("UPDATE controle.lote_ingestao SET status = 'PROMOVIDO_SILVER'")));

        verify(jdbcTemplate, never()).execute(argThat((String sql) -> sql != null && sql.contains("gold.mapa_camada")));
        verify(jdbcTemplate, never()).execute(argThat((String sql) -> sql != null && sql.contains("gold.regra_calculo")));
        verify(jdbcTemplate, never()).execute(argThat((String sql) -> sql != null && sql.contains("gold.tipo_indicador")));
    }

    @Test
    void limparGoldMarcaATabelaComoEmAndamentoAntesDeTruncarNaoSoDepois() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class))).thenReturn(1);
        semConstraintsParaDesligar();
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());

        doAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            if ("TRUNCATE TABLE gold.indicador_resultado".equals(sql)) {
                var progresso = progressoRegistry.obter().orElseThrow();
                // Bug corrigido: antes só atualizava DEPOIS do truncate terminar, e a tela
                // ficava sempre mostrando a tabela anterior como "em andamento" (parecia
                // travada - achado ao vivo em produção, ver javadoc do método).
                assertThat(progresso.tabelaAtual()).isEqualTo("gold.indicador_resultado");
                assertThat(progresso.tabelasProcessadas()).isEqualTo(1);
            }
            return null;
        }).when(jdbcTemplate).execute(any(String.class));

        service.limparGoldAssincrono();
    }

    @Test
    @SuppressWarnings("unchecked")
    void limparGoldDesabilitaAsConstraintsQueReferenciamAsTabelasAntesDeTruncarEReabilitaDepois() throws SQLException {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class))).thenReturn(0);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<RowMapper<Object>> mapperCaptor = ArgumentCaptor.forClass(RowMapper.class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        when(jdbcTemplate.query(sqlCaptor.capture(), mapperCaptor.capture(), argsCaptor.capture()))
                .thenAnswer(invocation -> {
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getString("dono")).thenReturn("GOLD");
                    when(rs.getString("tabela")).thenReturn("IMOVEL_PUBLICADO");
                    when(rs.getString("nome")).thenReturn("SYS_FK_123");
                    return List.of(mapperCaptor.getValue().mapRow(rs, 0));
                });
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());

        service.limparGoldAssincrono();

        assertThat(sqlCaptor.getValue())
                .contains("all_constraints")
                .contains("fk.constraint_type = 'R'")
                .contains("fk.status = 'ENABLED'")
                .contains("pk.owner = 'GOLD'");
        assertThat(argsCaptor.getValue()).contains("SOBREPOSICAO_PUBLICADA", "DESMATAMENTO_OTIMIZADO");

        InOrder ordem = inOrder(jdbcTemplate);
        ordem.verify(jdbcTemplate).execute(eq("ALTER TABLE GOLD.IMOVEL_PUBLICADO DISABLE CONSTRAINT SYS_FK_123"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.sobreposicao_publicada"));
        ordem.verify(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.desmatamento_otimizado"));
        ordem.verify(jdbcTemplate).execute(eq("ALTER TABLE GOLD.IMOVEL_PUBLICADO ENABLE CONSTRAINT SYS_FK_123"));
    }

    @Test
    void limparGoldReabilitaConstraintsMesmoSeUmTruncateFalharNoMeio() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class))).thenReturn(0);
        semConstraintsComNome("GOLD", "IMOVEL_PUBLICADO", "SYS_FK_123");
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());

        doThrow(new RuntimeException("Oracle fora do ar"))
                .when(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.indicador_resultado"));

        assertThatThrownBy(service::limparGoldAssincrono).isInstanceOf(RuntimeException.class);

        verify(jdbcTemplate).execute(eq("ALTER TABLE GOLD.IMOVEL_PUBLICADO ENABLE CONSTRAINT SYS_FK_123"));
        var progresso = progressoRegistry.obter().orElseThrow();
        assertThat(progresso.fase()).isEqualTo(FaseLimpezaGold.ERRO);
        assertThat(progresso.mensagemErro()).isEqualTo("Oracle fora do ar");
    }

    @SuppressWarnings("unchecked")
    private void semConstraintsComNome(String dono, String tabela, String nome) {
        when(jdbcTemplate.query(any(String.class), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<Object> mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    try {
                        when(rs.getString("dono")).thenReturn(dono);
                        when(rs.getString("tabela")).thenReturn(tabela);
                        when(rs.getString("nome")).thenReturn(nome);
                        return List.of(mapper.mapRow(rs, 0));
                    } catch (SQLException e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    @Test
    void limparGoldRecusaSeJaHaPublicacaoEmAndamentoENaoApagaNada() {
        when(goldPublicacaoService.obterStatusConsolidado())
                .thenReturn(new StatusGoldConsolidado(true, null, List.of()));

        assertThatThrownBy(service::validarPodeLimparGold).isInstanceOf(OperacaoEmAndamentoException.class);

        verify(jdbcTemplate, never()).execute(any(String.class));
    }

    @Test
    void limparGoldAssincronoRegistraErroNoProgressoSeUmaTabelaFalhar() {
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());
        semConstraintsParaDesligar();
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class))).thenReturn(5);
        doThrow(new RuntimeException("Oracle fora do ar"))
                .when(jdbcTemplate).execute(eq("TRUNCATE TABLE gold.indicador_resultado"));

        assertThatThrownBy(service::limparGoldAssincrono).isInstanceOf(RuntimeException.class);

        var progresso = progressoRegistry.obter().orElseThrow();
        assertThat(progresso.fase()).isEqualTo(FaseLimpezaGold.ERRO);
        assertThat(progresso.mensagemErro()).isEqualTo("Oracle fora do ar");
    }
}
