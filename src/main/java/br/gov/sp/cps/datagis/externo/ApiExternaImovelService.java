package br.gov.sp.cps.datagis.externo;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Dados da Gold para a API externa ("disponibilizar os dados da Gold pra
 * fora", autenticada por token - ver {@code TokenAcessoExternoFilter}). Le so
 * {@code gold.vw_api_imovel} (V092/V095) e a linhagem (indicador_versao +
 * indicador_versao_fonte) - nunca a Silver/Bronze direto, mesmo principio das outras
 * consultas da Gold (ConsultaIndicadoresService): o contrato externo nao pode quebrar
 * quando o calculo evoluir.
 */
@Service
public class ApiExternaImovelService {

    private static final int TAMANHO_PAGINA_PADRAO = 50;
    private static final int TAMANHO_PAGINA_MAXIMO = 200;

    private final JdbcTemplate jdbcTemplate;

    public ApiExternaImovelService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Um imovel, com geometria (WKT) e rastreabilidade (hash + fontes/lotes do calculo). */
    public Optional<ImovelExternoResponse> buscarPorCodigo(String codImovel) {
        List<ImovelExternoResponse> linhas = jdbcTemplate.query(
                """
                SELECT cod_imovel, indicador_versao_id, municipio_cod_ibge, municipio, area_ha,
                       SDO_UTIL.TO_WKTGEOMETRY(geometria) AS geometria_wkt,
                       valor_icv, valor_irl, valor_irl_deficit_ha, valor_iapp, valor_iapp_passivo_ha,
                       valor_isap, valor_iae, valor_idesmat, valor_ifc, data_publicacao
                  FROM gold.vw_api_imovel
                 WHERE cod_imovel = ?
                """,
                ApiExternaImovelService::mapearImovel, codImovel);
        if (linhas.isEmpty()) {
            return Optional.empty();
        }
        ImovelExternoResponse imovel = linhas.get(0);
        return Optional.of(imovel.comRastreabilidade(buscarRastreabilidade(imovel.indicadorVersaoId())));
    }

    /** Listagem resumida (sem geometria - payload pesado), paginada, filtro opcional por município. */
    public PaginaImoveisExternoResponse listar(Long municipioCodIbge, Integer pagina, Integer tamanho) {
        int paginaValida = pagina == null || pagina < 0 ? 0 : pagina;
        int tamanhoValido = tamanho == null || tamanho <= 0
                ? TAMANHO_PAGINA_PADRAO : Math.min(tamanho, TAMANHO_PAGINA_MAXIMO);

        long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM gold.vw_api_imovel WHERE (? IS NULL OR municipio_cod_ibge = ?)",
                Long.class, municipioCodIbge, municipioCodIbge);

        List<ImovelResumoExternoResponse> itens = jdbcTemplate.query(
                """
                SELECT cod_imovel, municipio_cod_ibge, municipio, area_ha,
                       valor_icv, valor_irl, valor_iapp, valor_isap, valor_iae, valor_idesmat, valor_ifc,
                       data_publicacao
                  FROM gold.vw_api_imovel
                 WHERE (? IS NULL OR municipio_cod_ibge = ?)
                 ORDER BY cod_imovel
                OFFSET ? ROWS FETCH NEXT ? ROWS ONLY
                """,
                ApiExternaImovelService::mapearResumo,
                municipioCodIbge, municipioCodIbge, paginaValida * tamanhoValido, tamanhoValido);

        return new PaginaImoveisExternoResponse(itens, paginaValida, tamanhoValido, total);
    }

    private List<FonteUsadaExternoResponse> buscarRastreabilidade(Long indicadorVersaoId) {
        return jdbcTemplate.query(
                """
                SELECT iv.hash_versao, iv.data_processamento,
                       ivf.fonte_dado_id, fd.nome AS fonte_dado_nome, ivf.lote_ingestao_id
                  FROM gold.indicador_versao iv
                  JOIN gold.indicador_versao_fonte ivf ON ivf.indicador_versao_id = iv.id
                  LEFT JOIN controle.fonte_dado fd ON fd.id = ivf.fonte_dado_id
                 WHERE iv.id = ?
                 ORDER BY fd.nome
                """,
                (rs, linha) -> new FonteUsadaExternoResponse(
                        rs.getString("hash_versao"),
                        rs.getTimestamp("data_processamento").toLocalDateTime(),
                        rs.getLong("fonte_dado_id"),
                        rs.getString("fonte_dado_nome"),
                        rs.getLong("lote_ingestao_id")),
                indicadorVersaoId);
    }

    private static ImovelExternoResponse mapearImovel(ResultSet rs, int linha) throws SQLException {
        return new ImovelExternoResponse(
                rs.getString("cod_imovel"),
                numeroOuNull(rs, "indicador_versao_id"),
                numeroOuNull(rs, "municipio_cod_ibge"),
                rs.getString("municipio"),
                doubleOuNull(rs, "area_ha"),
                rs.getString("geometria_wkt"),
                doubleOuNull(rs, "valor_icv"),
                doubleOuNull(rs, "valor_irl"),
                doubleOuNull(rs, "valor_irl_deficit_ha"),
                doubleOuNull(rs, "valor_iapp"),
                doubleOuNull(rs, "valor_iapp_passivo_ha"),
                doubleOuNull(rs, "valor_isap"),
                doubleOuNull(rs, "valor_iae"),
                doubleOuNull(rs, "valor_idesmat"),
                doubleOuNull(rs, "valor_ifc"),
                dataOuNull(rs, "data_publicacao"),
                List.of());
    }

    private static ImovelResumoExternoResponse mapearResumo(ResultSet rs, int linha) throws SQLException {
        return new ImovelResumoExternoResponse(
                rs.getString("cod_imovel"),
                numeroOuNull(rs, "municipio_cod_ibge"),
                rs.getString("municipio"),
                doubleOuNull(rs, "area_ha"),
                doubleOuNull(rs, "valor_icv"),
                doubleOuNull(rs, "valor_irl"),
                doubleOuNull(rs, "valor_iapp"),
                doubleOuNull(rs, "valor_isap"),
                doubleOuNull(rs, "valor_iae"),
                doubleOuNull(rs, "valor_idesmat"),
                doubleOuNull(rs, "valor_ifc"),
                dataOuNull(rs, "data_publicacao"));
    }

    private static Long numeroOuNull(ResultSet rs, String coluna) throws SQLException {
        long valor = rs.getLong(coluna);
        return rs.wasNull() ? null : valor;
    }

    private static Double doubleOuNull(ResultSet rs, String coluna) throws SQLException {
        double valor = rs.getDouble(coluna);
        return rs.wasNull() ? null : valor;
    }

    private static LocalDateTime dataOuNull(ResultSet rs, String coluna) throws SQLException {
        var timestamp = rs.getTimestamp(coluna);
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    public record ImovelExternoResponse(
            String codImovel,
            Long indicadorVersaoId,
            Long municipioCodIbge,
            String municipio,
            Double areaHa,
            String geometriaWkt,
            Double valorIcv,
            Double valorIrl,
            Double valorIrlDeficitHa,
            Double valorIapp,
            Double valorIappPassivoHa,
            Double valorIsap,
            Double valorIae,
            Double valorIdesmat,
            Double valorIfc,
            LocalDateTime dataPublicacao,
            List<FonteUsadaExternoResponse> rastreabilidade) {

        ImovelExternoResponse comRastreabilidade(List<FonteUsadaExternoResponse> fontes) {
            return new ImovelExternoResponse(codImovel, indicadorVersaoId, municipioCodIbge, municipio, areaHa,
                    geometriaWkt, valorIcv, valorIrl, valorIrlDeficitHa, valorIapp, valorIappPassivoHa, valorIsap,
                    valorIae, valorIdesmat, valorIfc, dataPublicacao, fontes);
        }
    }

    /** Uma fonte/lote que entrou no calculo da versao vigente do imovel - a "prova". */
    public record FonteUsadaExternoResponse(
            String hashVersao,
            LocalDateTime dataProcessamento,
            Long fonteDadoId,
            String fonteDadoNome,
            Long loteIngestaoId) {
    }

    public record ImovelResumoExternoResponse(
            String codImovel,
            Long municipioCodIbge,
            String municipio,
            Double areaHa,
            Double valorIcv,
            Double valorIrl,
            Double valorIapp,
            Double valorIsap,
            Double valorIae,
            Double valorIdesmat,
            Double valorIfc,
            LocalDateTime dataPublicacao) {
    }

    public record PaginaImoveisExternoResponse(
            List<ImovelResumoExternoResponse> itens, int pagina, int tamanho, long total) {
    }
}
