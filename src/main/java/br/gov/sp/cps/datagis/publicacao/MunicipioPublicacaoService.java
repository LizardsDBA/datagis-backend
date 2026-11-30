package br.gov.sp.cps.datagis.publicacao;

import br.gov.sp.cps.datagis.config.OperacaoEmAndamentoException;
import br.gov.sp.cps.datagis.controle.CoberturaGeoJson;
import br.gov.sp.cps.datagis.gold.GoldPublicacaoService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKTReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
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

    private static final Logger log = LoggerFactory.getLogger(MunicipioPublicacaoService.class);

    private final JdbcTemplate jdbcTemplate;
    private final GoldPublicacaoService goldPublicacaoService;
    private final ProgressoLimpezaGoldRegistry progressoLimpezaGoldRegistry;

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

    public MunicipioPublicacaoService(
            JdbcTemplate jdbcTemplate,
            GoldPublicacaoService goldPublicacaoService,
            ProgressoLimpezaGoldRegistry progressoLimpezaGoldRegistry) {
        this.jdbcTemplate = jdbcTemplate;
        this.goldPublicacaoService = goldPublicacaoService;
        this.progressoLimpezaGoldRegistry = progressoLimpezaGoldRegistry;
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
                 ORDER BY CASE WHEN COUNT(ir.id) > 0 THEN 0 ELSE 1 END, m.nome
                """,
                (rs, linha) -> new MunicipioPublicacaoResponse(
                        rs.getLong("cod_ibge"),
                        rs.getString("nome"),
                        rs.getLong("qtd_imoveis"),
                        rs.getInt("incluir_publicacao") == 1));
    }

    /**
     * Geometria dos 399 municípios direto da Silver, em GeoJSON - achado ao vivo
     * (2026-11-29): a tela de seleção no mapa usava a camada {@code MUNICIPIO} publicada na
     * Gold, que só existe depois de uma publicação; "Limpar a Gold" (ou um ambiente que
     * nunca publicou) deixava essa tela, cuja função é justamente configurar o recorte
     * ANTES de publicar, sem nenhum polígono pra clicar - uma trava circular. A Silver
     * sempre tem os 399 municípios (vem da ingestão, não da Gold), então é a fonte certa
     * aqui, nunca a Gold.
     *
     * <p>Sem GeoTools/jts-io-geojson (não vem no {@code jts-core} desta versão, confirmado
     * no jar - mesma pegadinha do CLAUDE.md §5.6/§5.8 item 6): WKT vem do Oracle
     * ({@code SDO_UTIL.TO_WKTGEOMETRY}), vira {@link org.locationtech.jts.geom.Geometry}
     * via {@link WKTReader}, e {@link CoberturaGeoJson} (já usado por
     * {@code ConjuntoService}) converte pra GeoJSON sem precisar de libs novas.
     */
    public Map<String, Object> listarGeometriaMunicipios() {
        WKTReader leitorWkt = new WKTReader();
        List<Map<String, Object>> features = jdbcTemplate.query(
                """
                SELECT cod_ibge, nome, SDO_UTIL.TO_WKTGEOMETRY(geometria) AS wkt
                  FROM silver.municipio
                 WHERE geometria IS NOT NULL
                """,
                (rs, linha) -> {
                    try {
                        var geometria = leitorWkt.read(rs.getString("wkt"));
                        return Map.<String, Object>of(
                                "type", "Feature",
                                "properties", Map.of(
                                        "COD_NATURAL", String.valueOf(rs.getLong("cod_ibge")),
                                        "ROTULO", rs.getString("nome")),
                                "geometry", CoberturaGeoJson.de(geometria));
                    } catch (ParseException e) {
                        throw new IllegalStateException(
                                "Geometria invalida para o municipio " + rs.getLong("cod_ibge"), e);
                    }
                });
        return Map.of("type", "FeatureCollection", "features", features);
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

    public static int quantidadeTabelasGold() {
        return TABELAS_GOLD_EM_ORDEM.size();
    }

    /**
     * Checagem síncrona antes de disparar a limpeza em segundo plano (ver
     * {@link #limparGoldAssincrono()}) - recusa de cara se já existe uma publicação da
     * Gold rodando, sem nem entrar na fila do executor assíncrono.
     */
    public void validarPodeLimparGold() {
        if (goldPublicacaoService.obterStatusConsolidado().algumEmAndamento()) {
            throw new OperacaoEmAndamentoException("Ja existe uma publicacao da Gold em andamento.");
        }
    }

    /**
     * Apaga todos os dados publicados na Gold (nunca os catálogos) e devolve os lotes de
     * PROMOVIDO_GOLD para PROMOVIDO_SILVER, para a tela de Lotes e Pipeline oferecer
     * "Migrar para Gold" de novo. Ferramenta de desenvolvimento/demonstração - não existe
     * confirmação a mais aqui além da já exigida pelo frontend antes de chamar.
     *
     * <p>Roda em segundo plano (LIZARDS-64) para a tela acompanhar o progresso tabela a
     * tabela via {@link ProgressoLimpezaGoldRegistry} - o controller já chamou
     * {@link #validarPodeLimparGold()} e {@code registry.iniciar(...)} antes desta chamada
     * (mesmo padrão de {@code IngestaoController}/{@code ProgressoExecucaoRegistry}: o
     * estado "em andamento" precisa existir antes de qualquer requisição concorrente
     * conseguir disparar outra limpeza).
     *
     * <p><b>{@code TRUNCATE}, não {@code DELETE}</b> - achado ao vivo (2026-11-29, Paraná
     * inteiro em produção): {@code DELETE FROM} sem filtro, numa tabela de milhões de
     * linhas, gera UNDO/REDO por linha e ainda precisa validar a FK de cada linha contra as
     * tabelas filhas - um único `DELETE FROM gold.indicador_versao` (4 milhões de linhas)
     * levou mais de 1h só pra escanear o próprio índice (confirmado via
     * {@code v$session_longops}, ~5% em 78min). {@code TRUNCATE} desaloca os blocos direto,
     * sem log de linha - ordens de magnitude mais rápido nesse volume.
     *
     * <p><b>Custo da troca - deixa de ser tudo-ou-nada:</b> {@code TRUNCATE} é DDL, cada uma
     * comita sozinha (Oracle sempre comita implicitamente em DDL) - não dá pra envolver
     * numa {@code @Transactional} de verdade como o {@code DELETE} dava. Se falhar no meio,
     * algumas tabelas já ficam vazias e outras não (a tela mostra exatamente onde parou,
     * via {@link ProgressoLimpezaGoldRegistry}) - rodar de novo é seguro (truncar tabela já
     * vazia não dá erro), só não é atômico como antes. Aceitável pra uma ferramenta de
     * dev/demonstração, não pra dado de produção real.
     *
     * <p><b>FK entre as próprias tabelas da Gold bloqueiam o `TRUNCATE` do lado pai</b>
     * mesmo com o filho já vazio (ORA-02266) - diferente do `DELETE`, a ordem de
     * {@link #TABELAS_GOLD_EM_ORDEM} sozinha não resolve. {@link
     * #desabilitarConstraintsQueReferenciam} descobre em tempo de execução (via
     * {@code all_constraints}, nunca nome de constraint fixo no código - mesma lição do
     * CLAUDE.md §9.35 sobre referência hard-coded que desatualiza) quais FKs apontam pra
     * alguma das 11 tabelas e desliga só essas antes de truncar; o {@code finally} sempre
     * tenta religar, mesmo se um truncate no meio falhar.
     */
    @Async("datagisTaskExecutor")
    public void limparGoldAssincrono() {
        Map<String, Integer> linhasPorTabela = new LinkedHashMap<>();
        List<ConstraintReferenciando> constraintsDesligadas = List.of();
        try {
            constraintsDesligadas = desabilitarConstraintsQueReferenciam(TABELAS_GOLD_EM_ORDEM);
            int processadas = 0;
            for (String tabela : TABELAS_GOLD_EM_ORDEM) {
                // Marca "truncando agora" ANTES de rodar - diferente do DELETE antigo, que só
                // atualizava depois (a tela ficava sempre um passo atrás, parecendo travada
                // numa tabela que já tinha terminado - achado no mesmo incidente acima).
                progressoLimpezaGoldRegistry.atualizar(tabela, processadas, linhasPorTabela);
                int linhas = contarLinhas(tabela);
                jdbcTemplate.execute("TRUNCATE TABLE " + tabela);
                linhasPorTabela.put(tabela, linhas);
                processadas++;
                progressoLimpezaGoldRegistry.atualizar(tabela, processadas, linhasPorTabela);
            }
            jdbcTemplate.update(
                    "UPDATE controle.lote_ingestao SET status = 'PROMOVIDO_SILVER' WHERE status = 'PROMOVIDO_GOLD'");
            progressoLimpezaGoldRegistry.concluir(linhasPorTabela);
        } catch (RuntimeException e) {
            log.error("Erro ao limpar a Gold: {}", e.getMessage(), e);
            progressoLimpezaGoldRegistry.falhar(e.getMessage());
            throw e;
        } finally {
            reabilitarConstraints(constraintsDesligadas);
        }
    }

    private int contarLinhas(String tabela) {
        Integer total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + tabela, Integer.class);
        return total == null ? 0 : total;
    }

    /**
     * FKs (de qualquer tabela) que referenciam a chave de alguma das tabelas informadas -
     * essas são as que bloqueiam o {@code TRUNCATE} do lado pai (ORA-02266) e precisam ser
     * desligadas antes. Descoberto em tempo de execução via {@code all_constraints}, nunca
     * por nome fixo (ver javadoc de {@link #limparGoldAssincrono()}).
     */
    private List<ConstraintReferenciando> desabilitarConstraintsQueReferenciam(List<String> tabelasComSchema) {
        List<String> nomesTabelas = tabelasComSchema.stream()
                .map(t -> t.substring(t.indexOf('.') + 1).toUpperCase())
                .toList();
        String placeholders = nomesTabelas.stream().map(t -> "?").collect(Collectors.joining(","));
        List<ConstraintReferenciando> encontradas = jdbcTemplate.query(
                """
                SELECT fk.owner AS dono, fk.table_name AS tabela, fk.constraint_name AS nome
                  FROM all_constraints fk
                  JOIN all_constraints pk
                    ON pk.owner = fk.r_owner AND pk.constraint_name = fk.r_constraint_name
                 WHERE fk.constraint_type = 'R'
                   AND fk.status = 'ENABLED'
                   AND pk.owner = 'GOLD'
                   AND pk.table_name IN (%s)
                """
                        .formatted(placeholders),
                (rs, i) -> new ConstraintReferenciando(
                        rs.getString("dono"), rs.getString("tabela"), rs.getString("nome")),
                nomesTabelas.toArray());
        for (ConstraintReferenciando c : encontradas) {
            jdbcTemplate.execute(
                    "ALTER TABLE " + c.dono() + "." + c.tabela() + " DISABLE CONSTRAINT " + c.nome());
        }
        return encontradas;
    }

    private void reabilitarConstraints(List<ConstraintReferenciando> constraints) {
        for (ConstraintReferenciando c : constraints) {
            jdbcTemplate.execute(
                    "ALTER TABLE " + c.dono() + "." + c.tabela() + " ENABLE CONSTRAINT " + c.nome());
        }
    }

    private record ConstraintReferenciando(String dono, String tabela, String nome) {
    }

    public record MunicipioPublicacaoResponse(
            Long codIbge, String nome, long qtdImoveis, boolean incluirPublicacao) {
    }

    public record MunicipioPublicacaoRequest(Long codIbge, boolean incluirPublicacao) {
    }
}
