package br.gov.sp.cps.datagis.publicacao;

import java.time.LocalDateTime;
import java.util.Map;

/** DTO de resposta de {@code GET /api/admin/publicacao/limpar-gold/status} - já traz o percentual calculado. */
public record ProgressoLimpezaGoldResponse(
        String fase,
        String tabelaAtual,
        int tabelasProcessadas,
        int totalTabelas,
        Integer percentual,
        Map<String, Integer> linhasPorTabela,
        int totalLinhasRemovidas,
        String mensagemErro,
        LocalDateTime atualizadoEm) {

    public static ProgressoLimpezaGoldResponse de(ProgressoLimpezaGold progresso) {
        return new ProgressoLimpezaGoldResponse(
                progresso.fase().name(),
                progresso.tabelaAtual(),
                progresso.tabelasProcessadas(),
                progresso.totalTabelas(),
                calcularPercentual(progresso.tabelasProcessadas(), progresso.totalTabelas()),
                progresso.linhasPorTabela(),
                progresso.linhasPorTabela().values().stream().mapToInt(Integer::intValue).sum(),
                progresso.mensagemErro(),
                progresso.atualizadoEm());
    }

    /** Sem limpeza em andamento (ou nunca executada) - a tela trata como ocioso. */
    public static ProgressoLimpezaGoldResponse ocioso() {
        return new ProgressoLimpezaGoldResponse(null, null, 0, 0, null, Map.of(), 0, null, null);
    }

    private static Integer calcularPercentual(int processadas, int total) {
        if (total <= 0) {
            return null;
        }
        return (int) Math.min(100, Math.round((processadas * 100.0) / total));
    }
}
