package br.gov.sp.cps.datagis.publicacao;

import br.gov.sp.cps.datagis.config.OperacaoEmAndamentoException;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoRequest;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoResponse;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Configuração de publicação por município (LIZARDS-64). Rotas sob {@code /api/admin/publicacao},
 * cobertas no {@code SecurityConfig} pela permissão {@code publicacao:configurar} - só o
 * perfil Administrador tem.
 */
@RestController
@RequestMapping("/api/admin/publicacao")
public class MunicipioPublicacaoController {

    private final MunicipioPublicacaoService service;
    private final ProgressoLimpezaGoldRegistry progressoRegistry;

    public MunicipioPublicacaoController(MunicipioPublicacaoService service, ProgressoLimpezaGoldRegistry progressoRegistry) {
        this.service = service;
        this.progressoRegistry = progressoRegistry;
    }

    @GetMapping("/municipios")
    public List<MunicipioPublicacaoResponse> listarMunicipios() {
        return service.listarMunicipios();
    }

    /**
     * Geometria dos municípios para a tela desenhar o mapa de seleção - vem da Silver, não
     * da Gold (ver javadoc de {@link MunicipioPublicacaoService#listarGeometriaMunicipios()}),
     * então funciona mesmo antes da primeira publicação ou logo depois de "Limpar a Gold".
     */
    @GetMapping("/municipios/geometria")
    public Map<String, Object> listarGeometriaMunicipios() {
        return service.listarGeometriaMunicipios();
    }

    @PutMapping("/municipios")
    public ResponseEntity<Void> salvarSelecao(@RequestBody List<MunicipioPublicacaoRequest> selecao) {
        service.salvarSelecao(selecao);
        return ResponseEntity.noContent().build();
    }

    /**
     * Dispara a limpeza da Gold em segundo plano e responde imediatamente com 202, igual
     * ao padrão de ingestão/transição/publicação Gold (CLAUDE.md §10.9/§10.10) - a tela
     * acompanha pelo polling em {@link #statusLimpezaGold()}.
     */
    @PostMapping("/limpar-gold")
    public ResponseEntity<ProgressoLimpezaGoldResponse> limparGold() {
        if (progressoRegistry.isExecutando()) {
            throw new OperacaoEmAndamentoException("Já existe uma limpeza da Gold em andamento.");
        }
        service.validarPodeLimparGold();
        progressoRegistry.iniciar(MunicipioPublicacaoService.quantidadeTabelasGold());
        service.limparGoldAssincrono();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(statusLimpezaGold());
    }

    /** Progresso da limpeza em andamento (ou da última concluída), para a tela sondar (polling). */
    @GetMapping("/limpar-gold/status")
    public ProgressoLimpezaGoldResponse statusLimpezaGold() {
        return progressoRegistry.obter()
                .map(ProgressoLimpezaGoldResponse::de)
                .orElseGet(ProgressoLimpezaGoldResponse::ocioso);
    }
}
