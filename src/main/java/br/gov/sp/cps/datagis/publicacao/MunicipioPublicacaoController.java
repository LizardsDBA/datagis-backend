package br.gov.sp.cps.datagis.publicacao;

import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoRequest;
import br.gov.sp.cps.datagis.publicacao.MunicipioPublicacaoService.MunicipioPublicacaoResponse;
import java.util.List;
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

    public MunicipioPublicacaoController(MunicipioPublicacaoService service) {
        this.service = service;
    }

    @GetMapping("/municipios")
    public List<MunicipioPublicacaoResponse> listarMunicipios() {
        return service.listarMunicipios();
    }

    @PutMapping("/municipios")
    public ResponseEntity<Void> salvarSelecao(@RequestBody List<MunicipioPublicacaoRequest> selecao) {
        service.salvarSelecao(selecao);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/limpar-gold")
    public LimparGoldResponse limparGold() {
        return new LimparGoldResponse(service.limparGold());
    }

    public record LimparGoldResponse(int linhasRemovidas) {
    }
}
