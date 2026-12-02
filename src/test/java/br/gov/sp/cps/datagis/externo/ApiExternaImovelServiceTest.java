package br.gov.sp.cps.datagis.externo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class ApiExternaImovelServiceTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final ApiExternaImovelService service = new ApiExternaImovelService(jdbcTemplate);

    @Test
    @SuppressWarnings("unchecked")
    void buscarPorCodigoDevolveOImovelComRastreabilidade() throws SQLException {
        ArgumentCaptor<RowMapper<Object>> mapperImovel = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbcTemplate.query(any(String.class), mapperImovel.capture(), eq("PR-123")))
                .thenAnswer(inv -> List.of(mapperImovel.getValue().mapRow(linhaImovel(), 0)));

        ArgumentCaptor<RowMapper<Object>> mapperFonte = ArgumentCaptor.forClass(RowMapper.class);
        when(jdbcTemplate.query(any(String.class), mapperFonte.capture(), eq(42L)))
                .thenAnswer(inv -> List.of(mapperFonte.getValue().mapRow(linhaFonte(), 0)));

        Optional<ApiExternaImovelService.ImovelExternoResponse> resultado = service.buscarPorCodigo("PR-123");

        assertThat(resultado).isPresent();
        var imovel = resultado.get();
        assertThat(imovel.codImovel()).isEqualTo("PR-123");
        assertThat(imovel.municipioCodIbge()).isEqualTo(4106902L);
        assertThat(imovel.municipio()).isEqualTo("Curitiba");
        assertThat(imovel.geometriaWkt()).startsWith("POLYGON");
        assertThat(imovel.valorIcv()).isEqualTo(20.5);
        assertThat(imovel.rastreabilidade()).hasSize(1);
        assertThat(imovel.rastreabilidade().get(0).hashVersao()).isEqualTo("hash-abc");
        assertThat(imovel.rastreabilidade().get(0).fonteDadoNome()).isEqualTo("CAR - Imoveis (PR)");
        assertThat(imovel.rastreabilidade().get(0).loteIngestaoId()).isEqualTo(7L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void buscarPorCodigoDevolveVazioQuandoNaoAcha() {
        when(jdbcTemplate.query(any(String.class), any(RowMapper.class), eq("PR-999"))).thenReturn(List.of());

        assertThat(service.buscarPorCodigo("PR-999")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarPaginaComTamanhoPadraoETotal() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Long.class), eq((Long) null), eq((Long) null)))
                .thenReturn(120L);
        when(jdbcTemplate.query(any(String.class), any(RowMapper.class), eq((Long) null), eq((Long) null), eq(0), eq(50)))
                .thenReturn(List.of());

        var pagina = service.listar(null, null, null);

        assertThat(pagina.pagina()).isEqualTo(0);
        assertThat(pagina.tamanho()).isEqualTo(50);
        assertThat(pagina.total()).isEqualTo(120);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listarRespeitaOTamanhoMaximoEOOffsetDaPagina() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Long.class), eq(4106902L), eq(4106902L)))
                .thenReturn(0L);
        when(jdbcTemplate.query(any(String.class), any(RowMapper.class), eq(4106902L), eq(4106902L), eq(600), eq(200)))
                .thenReturn(List.of());

        var pagina = service.listar(4106902L, 3, 999);

        assertThat(pagina.tamanho()).isEqualTo(200);
        verify(jdbcTemplate).query(any(String.class), any(RowMapper.class), eq(4106902L), eq(4106902L), eq(600), eq(200));
    }

    @Test
    void listarIgnoraPaginaNegativaETamanhoZeroOuNegativo() {
        when(jdbcTemplate.queryForObject(any(String.class), eq(Long.class), eq((Long) null), eq((Long) null)))
                .thenReturn(0L);

        var pagina = service.listar(null, -5, 0);

        assertThat(pagina.pagina()).isEqualTo(0);
        assertThat(pagina.tamanho()).isEqualTo(50);
    }

    private static ResultSet linhaImovel() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("cod_imovel")).thenReturn("PR-123");
        when(rs.getLong("indicador_versao_id")).thenReturn(42L);
        when(rs.getLong("municipio_cod_ibge")).thenReturn(4106902L);
        when(rs.getString("municipio")).thenReturn("Curitiba");
        when(rs.getDouble("area_ha")).thenReturn(10.5);
        when(rs.getString("geometria_wkt")).thenReturn("POLYGON((0 0, 1 0, 1 1, 0 0))");
        when(rs.getDouble("valor_icv")).thenReturn(20.5);
        when(rs.getDouble("valor_irl")).thenReturn(18.0);
        when(rs.getDouble("valor_irl_deficit_ha")).thenReturn(0.0);
        when(rs.getDouble("valor_iapp")).thenReturn(90.0);
        when(rs.getDouble("valor_iapp_passivo_ha")).thenReturn(0.0);
        when(rs.getDouble("valor_isap")).thenReturn(0.0);
        when(rs.getDouble("valor_iae")).thenReturn(0.0);
        when(rs.getDouble("valor_idesmat")).thenReturn(0.0);
        when(rs.getDouble("valor_ifc")).thenReturn(0.0);
        when(rs.getTimestamp("data_publicacao")).thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 11, 1, 10, 0)));
        return rs;
    }

    private static ResultSet linhaFonte() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("hash_versao")).thenReturn("hash-abc");
        when(rs.getTimestamp("data_processamento")).thenReturn(Timestamp.valueOf(LocalDateTime.of(2026, 11, 1, 9, 0)));
        when(rs.getLong("fonte_dado_id")).thenReturn(3L);
        when(rs.getString("fonte_dado_nome")).thenReturn("CAR - Imoveis (PR)");
        when(rs.getLong("lote_ingestao_id")).thenReturn(7L);
        return rs;
    }
}
