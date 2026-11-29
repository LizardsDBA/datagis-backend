package br.gov.sp.cps.datagis.publicacao;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Guarda o progresso da limpeza da Gold mais recente, só em memória - mesmo motivo do
 * {@code ProgressoExecucaoRegistry} da ingestão (a gravação roda numa única
 * {@code @Transactional}, então nada externo enxerga uma linha sequer até o commit final;
 * o progresso precisa vir de um sinal que o próprio processo escreve enquanto roda).
 *
 * <p>Sem chave: diferente da ingestão (1 execução por fonte), só existe 1 Gold pra limpar
 * por vez - um único estado global, sobrescrito a cada chamada. Não sobrevive a restart do
 * backend; cosmético, já que a limpeza em si é atômica (tudo ou nada).
 */
@Component
public class ProgressoLimpezaGoldRegistry {

    private final AtomicReference<ProgressoLimpezaGold> estado = new AtomicReference<>();

    public void iniciar(int totalTabelas) {
        estado.set(new ProgressoLimpezaGold(
                FaseLimpezaGold.INICIANDO, null, 0, totalTabelas, new LinkedHashMap<>(), null, LocalDateTime.now()));
    }

    public void atualizar(String tabelaAtual, int tabelasProcessadas, Map<String, Integer> linhasPorTabelaAteAgora) {
        ProgressoLimpezaGold atual = estado.get();
        int total = atual != null ? atual.totalTabelas() : tabelasProcessadas;
        estado.set(new ProgressoLimpezaGold(
                FaseLimpezaGold.APAGANDO,
                tabelaAtual,
                tabelasProcessadas,
                total,
                new LinkedHashMap<>(linhasPorTabelaAteAgora),
                null,
                LocalDateTime.now()));
    }

    public void concluir(Map<String, Integer> linhasPorTabela) {
        ProgressoLimpezaGold atual = estado.get();
        int total = atual != null ? atual.totalTabelas() : linhasPorTabela.size();
        estado.set(new ProgressoLimpezaGold(
                FaseLimpezaGold.CONCLUIDO,
                null,
                linhasPorTabela.size(),
                total,
                new LinkedHashMap<>(linhasPorTabela),
                null,
                LocalDateTime.now()));
    }

    public void falhar(String mensagem) {
        ProgressoLimpezaGold atual = estado.get();
        int processadas = atual != null ? atual.tabelasProcessadas() : 0;
        int total = atual != null ? atual.totalTabelas() : 0;
        Map<String, Integer> linhas = atual != null ? atual.linhasPorTabela() : Map.of();
        estado.set(new ProgressoLimpezaGold(
                FaseLimpezaGold.ERRO,
                null,
                processadas,
                total,
                new LinkedHashMap<>(linhas),
                mensagem,
                LocalDateTime.now()));
    }

    public Optional<ProgressoLimpezaGold> obter() {
        return Optional.ofNullable(estado.get());
    }

    /** true se já existe uma limpeza em andamento (nem CONCLUIDO, nem ERRO, nem nunca iniciada). */
    public boolean isExecutando() {
        return obter()
                .map(p -> p.fase() == FaseLimpezaGold.INICIANDO || p.fase() == FaseLimpezaGold.APAGANDO)
                .orElse(false);
    }
}
