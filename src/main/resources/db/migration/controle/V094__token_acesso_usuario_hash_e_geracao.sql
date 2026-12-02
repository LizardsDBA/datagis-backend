-- Token de acesso de verdade (API externa): ate aqui token_acesso_usuario
-- (V090) so guardava se o administrador liberou ou nao a CAPACIDADE de ter token - o
-- valor em si nunca existiu.
--
-- Guarda so o HASH (SHA-256, hex, 64 caracteres), nunca o token em claro - mesmo
-- principio de senha (o Keycloak tambem nunca guarda senha em claro). O valor gerado e
-- mostrado pro usuario uma unica vez, na hora (tela "Minha conta"); se perder, gera outro
-- e o anterior para de funcionar (so um token ativo por usuario, troca o hash direto).
--
-- Indice no hash: e por ele que o filtro de autenticacao da API externa busca quem e o
-- dono do token, numa tabela que cresce 1 linha por usuario (poucas), mas o calculo e o
-- mesmo caminho de toda requisicao externa - nao custa garantir o acesso indexado.
ALTER TABLE ${controleSchema}.token_acesso_usuario ADD (
    token_hash  VARCHAR2(64),
    gerado_em   TIMESTAMP
);

CREATE INDEX ${controleSchema}.ix_token_acesso_hash
    ON ${controleSchema}.token_acesso_usuario (token_hash);
