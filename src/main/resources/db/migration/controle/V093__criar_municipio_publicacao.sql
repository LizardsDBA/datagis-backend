-- Configuracao de publicacao por municipio (LIZARDS-64): tela de administracao que
-- decide quais municipios entram quando a Gold e (re)publicada. Motivo: o Paraná inteiro
-- (~559 mil imoveis) deixa a demonstracao online lenta - GET /api/indicadores/imoveis
-- chega a 212MB/10-14s, e publicar a Gold inteira leva 14-15h (CLAUDE.md §9.56). Reduzir
-- o recorte aqui, limpar a Gold pela mesma tela e republicar (botao "Migrar para Gold" em
-- Lotes e Pipeline) resolve os dois sem reingerir nada - Bronze e Silver continuam com o
-- Paraná inteiro guardado, intactos, pra quando a entrega final precisar do estado cheio.
--
-- Sem FK pra silver.municipio: cross-schema, mesmo padrao ja usado no resto do projeto
-- pra nao exigir o grant adicional que uma FK cross-schema pede (CLAUDE.md §2.1) - a
-- integridade e responsabilidade da aplicacao, como a linhagem fonte_dado_id/
-- lote_ingestao_id na Silver.
--
-- Ausencia de linha pra um municipio = incluido (NVL para 1 em toda consulta que usa
-- esta tabela) - municipio nunca configurado continua valendo normalmente, sem quebrar
-- o comportamento de hoje (Paraná inteiro) ate alguem desmarcar algo pela tela.
CREATE TABLE ${controleSchema}.municipio_publicacao (
    municipio_id       NUMBER        PRIMARY KEY,
    incluir_publicacao NUMBER(1)     DEFAULT 1 NOT NULL,
    data_alt           TIMESTAMP     DEFAULT SYSTIMESTAMP NOT NULL
);
