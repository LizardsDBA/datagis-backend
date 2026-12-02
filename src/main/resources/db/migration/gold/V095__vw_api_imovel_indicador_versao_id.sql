-- API externa (continuacao da V092): o endpoint de rastreabilidade precisa
-- amarrar o imovel a indicador_versao (hash_versao + fontes/lotes que entraram no
-- calculo, indicador_versao_fonte) - a vw_api_imovel original nao expunha essa chave.
--
-- So acrescenta uma coluna (CREATE OR REPLACE, mesma view, mesmo filtro de versao
-- vigente da V092) - nao quebra quem ja consumisse o contrato anterior.
CREATE OR REPLACE VIEW ${goldSchema}.vw_api_imovel AS
WITH imovel_vigente AS (
    SELECT p.*,
           ROW_NUMBER() OVER (PARTITION BY p.cod_imovel
                              ORDER BY p.data_publicacao DESC, p.id DESC) AS ordem_versao
      FROM ${goldSchema}.imovel_publicado p
)
SELECT i.cod_imovel,
       i.indicador_versao_id,
       i.municipio_cod_ibge,
       m.rotulo AS municipio,
       i.area_ha,
       i.geometria,
       i.valor_icv,
       i.valor_irl,
       i.valor_irl_deficit_ha,
       i.valor_iapp,
       i.valor_iapp_passivo_ha,
       i.valor_isap,
       i.valor_iae,
       i.valor_idesmat,
       i.valor_ifc,
       i.data_publicacao
  FROM imovel_vigente i
  LEFT JOIN ${goldSchema}.vw_mapa_municipio m ON m.municipio_cod_ibge = i.municipio_cod_ibge
 WHERE i.ordem_versao = 1;
