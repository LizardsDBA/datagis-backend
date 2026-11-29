package br.gov.sp.cps.datagis.publicacao;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Estado de progresso de "Limpar a Gold", mantido só em memória (ver
 * {@link ProgressoLimpezaGoldRegistry}) - não é persistido no banco.
 *
 * @param tabelaAtual tabela sendo apagada agora (ou que acabou de ser apagada); null fora
 *                     da fase {@code APAGANDO}.
 * @param linhasPorTabela acumulado das tabelas já concluídas, na ordem em que foram
 *                         apagadas - a tela mostra de onde veio cada linha, não só o total.
 */
public record ProgressoLimpezaGold(
        FaseLimpezaGold fase,
        String tabelaAtual,
        int tabelasProcessadas,
        int totalTabelas,
        Map<String, Integer> linhasPorTabela,
        String mensagemErro,
        LocalDateTime atualizadoEm) {
}
