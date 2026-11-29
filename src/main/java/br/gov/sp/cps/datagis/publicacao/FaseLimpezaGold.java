package br.gov.sp.cps.datagis.publicacao;

/**
 * Fases de "Limpar a Gold" (LIZARDS-64), só para dar feedback de progresso na tela -
 * nenhuma regra de negócio depende deste enum. Mesmo motivo do {@code FaseExecucao} da
 * ingestão: sem isso, o usuário não tem como saber se a limpeza está de fato avançando
 * (11 tabelas, volume real pode levar bem mais que o instante do circuito de homologação)
 * ou travou.
 */
public enum FaseLimpezaGold {
    INICIANDO,
    APAGANDO,
    CONCLUIDO,
    ERRO
}
