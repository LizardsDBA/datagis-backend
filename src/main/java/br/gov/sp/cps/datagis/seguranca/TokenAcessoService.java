package br.gov.sp.cps.datagis.seguranca;

import br.gov.sp.cps.datagis.seguranca.KeycloakAdminClient.KcRole;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Regras do token de acesso (buscar dados da Gold pela API, sem passar pelas telas): so
 * usuario com o perfil Administrador pode ter o token liberado. Nao ha regra de senha
 * propria: basta o login de um Administrador (decisao da equipe, 2026-11-03).
 * A liberacao gravada ({@code controle.token_acesso_usuario}) so vale enquanto o usuario for
 * Administrador: tirar o perfil desliga o token ({@link #desligarSeNaoAdministrador}).
 *
 * <p>O token em si (API externa): 32 bytes aleatorios de
 * {@link SecureRandom}, codificados em Base64 URL-safe - da pra ir direto numa URL/query
 * string sem precisar escapar nada. So o hash SHA-256 (hex) e gravado
 * ({@code token_acesso_usuario.token_hash}); o valor em claro so existe na resposta de
 * {@link #gerar}, nunca mais depois disso - mesmo padrao de personal access token do
 * GitHub/GitLab, e mesmo principio de senha (nunca se guarda o valor, so o que da pra
 * conferir). Perder o token = gerar outro, que troca o hash e invalida o anterior na hora
 * (um so token ativo por usuario).
 */
@Service
public class TokenAcessoService {

    static final String PERFIL_EXIGIDO = Perfil.ADMINISTRADOR.codigo();

    static final String MENSAGEM_SO_ADMINISTRADOR =
            "So usuario com o perfil Administrador pode ter token de acesso";

    private static final int TAMANHO_TOKEN_BYTES = 32;

    private final TokenAcessoRepositorio tokens;
    private final KeycloakAdminClient keycloak;
    private final SecureRandom aleatorio = new SecureRandom();

    public TokenAcessoService(TokenAcessoRepositorio tokens, KeycloakAdminClient keycloak) {
        this.tokens = tokens;
        this.keycloak = keycloak;
    }

    /** Token liberado e o usuario ainda e Administrador ({@code perfis} = roles diretas dele). */
    public boolean ativo(String usuarioId, Collection<String> perfis) {
        return perfis.contains(PERFIL_EXIGIDO) && tokens.habilitado(usuarioId);
    }

    public boolean ativo(String usuarioId) {
        return ehAdministrador(usuarioId) && tokens.habilitado(usuarioId);
    }

    /** Liga ou desliga. Ligar exige o perfil Administrador; desligar vale para qualquer um. */
    public void definir(String usuarioId, boolean habilitado, String alteradoPor) {
        if (habilitado && !ehAdministrador(usuarioId)) {
            throw new IllegalArgumentException(MENSAGEM_SO_ADMINISTRADOR);
        }
        tokens.definir(usuarioId, habilitado, alteradoPor);
    }

    /** Se o usuario ja tem um token gerado (sem expor o valor). */
    public boolean possuiToken(String usuarioId) {
        return tokens.possuiToken(usuarioId);
    }

    /**
     * Gera um token novo, troca o hash gravado (o anterior para de funcionar na hora) e
     * devolve o valor em claro - unica vez que ele existe fora da memoria volatil desta
     * chamada. Exige token liberado e o perfil Administrador ainda valido, mesma regra de
     * {@link #ativo(String, Collection)}.
     */
    public String gerar(String usuarioId, Collection<String> perfis) {
        if (!ativo(usuarioId, perfis)) {
            throw new IllegalArgumentException(MENSAGEM_SO_ADMINISTRADOR + " e com o token liberado");
        }
        byte[] bytes = new byte[TAMANHO_TOKEN_BYTES];
        aleatorio.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.salvarHash(usuarioId, hash(token));
        return token;
    }

    public void revogar(String usuarioId) {
        tokens.revogar(usuarioId);
    }

    /**
     * Dono do token, se ele bater com algum hash gravado e liberado - usado pelo filtro de
     * autenticacao da API externa ({@code TokenAcessoExternoFilter}) a cada requisicao.
     */
    public Optional<String> usuarioDoToken(String tokenRecebido) {
        if (tokenRecebido == null || tokenRecebido.isBlank()) {
            return Optional.empty();
        }
        return tokens.usuarioDoHash(hash(tokenRecebido));
    }

    private static String hash(String valor) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(valor.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponivel na JVM", e);
        }
    }

    /** Cadastro de usuario ja com token: confere o perfil antes de criar no Keycloak. */
    public void validarCadastroComToken(Collection<String> roles) {
        if (roles == null || !roles.contains(PERFIL_EXIGIDO)) {
            throw new IllegalArgumentException(MENSAGEM_SO_ADMINISTRADOR);
        }
    }

    /** Depois de trocar os perfis: sem o Administrador, a liberacao do token cai. */
    public void desligarSeNaoAdministrador(String usuarioId, String alteradoPor) {
        if (!ehAdministrador(usuarioId) && tokens.habilitado(usuarioId)) {
            tokens.definir(usuarioId, false, alteradoPor);
        }
    }

    private boolean ehAdministrador(String usuarioId) {
        return keycloak.rolesDiretas(usuarioId).stream().map(KcRole::name).anyMatch(PERFIL_EXIGIDO::equals);
    }
}
