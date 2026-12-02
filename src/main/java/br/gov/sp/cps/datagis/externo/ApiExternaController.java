package br.gov.sp.cps.datagis.externo;

import br.gov.sp.cps.datagis.externo.ApiExternaImovelService.ImovelExternoResponse;
import br.gov.sp.cps.datagis.externo.ApiExternaImovelService.PaginaImoveisExternoResponse;
import br.gov.sp.cps.datagis.gold.ConsultaIndicadoresService;
import br.gov.sp.cps.datagis.gold.ConsultaMunicipioResponse;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API externa ("disponibilizar os dados da Gold pra fora", instituicoes
 * financeiras consultando indicadores de conformidade socioambiental). Autenticada por
 * {@code ?token=...}, nunca por JWT do Keycloak (ver {@code SecurityConfigExterno} e
 * {@code TokenAcessoExternoFilter}) - so GET, nenhuma rota de escrita.
 *
 * <p>So Gold, nunca Silver/Bronze direto (mesmo principio do portal): a view
 * {@code gold.vw_api_imovel} e o contrato, absorve mudanca de coluna/calculo sem quebrar
 * quem consome de fora.
 */
@RestController
@RequestMapping("/api/externo/v1")
public class ApiExternaController {

    private final ApiExternaImovelService imoveis;
    private final ConsultaIndicadoresService indicadores;

    public ApiExternaController(ApiExternaImovelService imoveis, ConsultaIndicadoresService indicadores) {
        this.imoveis = imoveis;
        this.indicadores = indicadores;
    }

    /**
     * Um imovel pelo codigo CAR: indicadores, geometria (WKT) e a rastreabilidade do
     * calculo (hash_versao + fontes/lotes que entraram) - a "prova" de que o dado e
     * verdadeiro, nao so o numero.
     */
    @GetMapping("/imoveis/{codImovel}")
    public ResponseEntity<ImovelExternoResponse> buscarImovel(@PathVariable String codImovel) {
        return imoveis.buscarPorCodigo(codImovel)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Listagem resumida (sem geometria), paginada - {@code tamanho} maximo 200,
     * padrao 50. Filtro opcional por municipio (codigo IBGE).
     */
    @GetMapping("/imoveis")
    public PaginaImoveisExternoResponse listarImoveis(
            @RequestParam(required = false) Long municipioCodIbge,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamanho) {
        return imoveis.listar(municipioCodIbge, pagina, tamanho);
    }

    /** Indicadores agregados por municipio - media ponderada pela area, mesmo dado da tela interna. */
    @GetMapping("/municipios")
    public List<ConsultaMunicipioResponse> listarMunicipios() {
        return indicadores.listarPorMunicipio();
    }
}
