package br.gov.sp.cps.datagis.publicacao;

import br.gov.sp.cps.datagis.config.OperacaoEmAndamentoException;
import br.gov.sp.cps.datagis.gold.GoldPublicacaoService;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Configuração de publicação por município (LIZARDS-64): tela de administração que decide
 * quais municípios entram quando a Gold é (re)publicada - reduz o recorte da demonstração
 * online sem reingerir nada (Bronze e Silver continuam com o Paraná inteiro guardado).
 *
 * <p>Ausência de linha em {@code controle.municipio_publicacao} = incluído (mesmo
 * comportamento de hoje); só os municípios explicitamente desmarcados pela tela entram na
 * tabela. {@link GoldPublicacaoService} lê essa configuração ao montar a lista de imóveis a
 * calcular/publicar e ao publicar a camada de mapa IMOVEL_RURAL.
 */
@Service
public class MunicipioPublicacaoService {

    private final JdbcTemplate jdbcTemplate;
    private final GoldPublicacaoService goldPublicacaoService;

    /**
     * Tabelas de dado da Gold, na ordem certa de FK (filhas antes das pais) - ver
     * CLAUDE.md §2.6 e as migrations V016/V018/V019/V067/V074. Os catálogos
     * (mapa_camada, regra_calculo, tipo_indicador) NUNCA entram aqui: são estruturais,
     * não dado publicado.
     */
    private static final List<String> TABELAS_GOLD_EM_ORDEM = List.of(
            "gold.sobreposicao_publicada",
            "gold.indicador_resultado",
            "gold.indicador_versao_fonte",
            "gold.imovel_publicado",
            "gold.indicador_versao",
            "gold.feature_publicada",
            "gold.publicacao_camada_mapa_erro",
            "gold.publicacao_camada_mapa",
            "gold.publicacao_indicadores_erro",
            "gold.publicacao_indicadores",
            "gold.desmatamento_otimizado");

    public MunicipioPublicacaoService(JdbcTemplate jdbcTemplate, GoldPublicacaoService goldPublicacaoService) {
        this.jdbcTemplate = jdbcTemplate;
        this.goldPublicacaoService = goldPublicacaoService;
    }

    /** Todos os municípios do Paraná, com a quantidade de imóveis na Silver e se estão
     *  incluídos na publicação hoje. */
    public List<MunicipioPublicacaoResponse> listarMunicipios() {
        return jdbcTemplate.query(
                """
                SELECT m.cod_ibge, m.nome, COUNT(ir.id) AS qtd_imoveis,
                       NVL(mp.incluir_publicacao, 1) AS incluir_publicacao
                  FROM silver.municipio m
                  LEFT JOIN silver.imovel_rural ir ON ir.municipio_id = m.id
                  LEFT JOIN controle.municipio_publicacao mp ON mp.municipio_id = m.id
                 GROUP BY m.cod_ibge, m.nome, NVL(mp.incluir_publicacao, 1)
                 ORDER BY m.nome
                """,
                (rs, linha) -> new MunicipioPublicacaoResponse(
                        rs.getLong("cod_ibge"),
                        rs.getString("nome"),
                        rs.getLong("qtd_imoveis"),
                        rs.getInt("incluir_publicacao") == 1));
    }

    /** Troca a configuração inteira: o que não vier assume o valor enviado (a tela sempre
     *  manda a lista completa dos municípios, igual ao padrão de FavoritoRepositorio). */
    @Transactional
    public void salvarSelecao(List<MunicipioPublicacaoRequest> selecao) {
        if (selecao == null || selecao.isEmpty()) {
            throw new IllegalArgumentException("Informe a lista de municipios");
        }
        jdbcTemplate.update("DELETE FROM controle.municipio_publicacao");
        for (MunicipioPublicacaoRequest item : selecao) {
            if (item.codIbge() == null) {
                throw new IllegalArgumentException("codIbge e obrigatorio em cada item");
            }
            jdbcTemplate.update(
                    """
                    INSERT INTO controle.municipio_publicacao (municipio_id, incluir_publicacao)
                    SELECT id, ? FROM silver.municipio WHERE cod_ibge = ?
                    """,
                    item.incluirPublicacao() ? 1 : 0, item.codIbge());
        }
    }

    /**
     * Apaga todos os dados publicados na Gold (nunca os catálogos) e devolve os lotes de
     * PROMOVIDO_GOLD para PROMOVIDO_SILVER, para a tela de Lotes e Pipeline oferecer
     * "Migrar para Gold" de novo. Ferramenta de desenvolvimento/demonstração - não existe
     * confirmação a mais aqui além da já exigida pelo frontend antes de chamar.
     */
    @Transactional
    public int limparGold() {
        if (goldPublicacaoService.obterStatusConsolidado().algumEmAndamento()) {
            throw new OperacaoEmAndamentoException("Ja existe uma publicacao da Gold em andamento.");
        }
        int totalRemovido = 0;
        for (String tabela : TABELAS_GOLD_EM_ORDEM) {
            totalRemovido += jdbcTemplate.update("DELETE FROM " + tabela);
        }
        jdbcTemplate.update(
                "UPDATE controle.lote_ingestao SET status = 'PROMOVIDO_SILVER' WHERE status = 'PROMOVIDO_GOLD'");
        return totalRemovido;
    }

    public record MunicipioPublicacaoResponse(
            Long codIbge, String nome, long qtdImoveis, boolean incluirPublicacao) {
    }

    public record MunicipioPublicacaoRequest(Long codIbge, boolean incluirPublicacao) {
    }
}
