package br.com.saudeConecta.application.organizacao;

import br.com.saudeConecta.application.assinatura.LimitePlanoService;
import br.com.saudeConecta.application.auth.AutenticacaoService;
import br.com.saudeConecta.application.cache.CacheEvictionService;
import br.com.saudeConecta.application.organizacao.dto.AtendimentoGestoresResponse;
import br.com.saudeConecta.application.organizacao.dto.GestorAtendimentoResponse;
import br.com.saudeConecta.application.organizacao.dto.HabilitarAtendimentoGestorRequest;
import br.com.saudeConecta.application.organizacao.dto.MeuAtendimentoResponse;
import br.com.saudeConecta.application.profissional.ProfissionalService;
import br.com.saudeConecta.application.usuario.EmailUnicoService;
import br.com.saudeConecta.application.historico.HistoricoDadosPessoaisService;
import br.com.saudeConecta.application.historico.SnapshotUtil;
import br.com.saudeConecta.domain.consulta.StatusConsulta;
import br.com.saudeConecta.domain.historicodadospessoais.EntidadeTipo;
import br.com.saudeConecta.infrastructure.persistence.repository.ConsultaRepository;
import br.com.saudeConecta.domain.FusoHorario;
import br.com.saudeConecta.config.tenant.RequiresTenant;
import br.com.saudeConecta.config.tenant.TenantAccessDeniedException;
import br.com.saudeConecta.config.tenant.TenantHelper;
import br.com.saudeConecta.domain.admin.AdminOrganizacao;
import br.com.saudeConecta.domain.endereco.Endereco;
import br.com.saudeConecta.domain.organizacao.Organizacao;
import br.com.saudeConecta.domain.profissional.Profissional;
import br.com.saudeConecta.domain.profissional.StatusProfissional;
import br.com.saudeConecta.domain.profissional.TipoProfissional;
import br.com.saudeConecta.domain.usuario.Usuario;
import br.com.saudeConecta.infrastructure.persistence.repository.AdminOrganizacaoRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.EnderecoRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.ProfissionalRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.TipoProfissionalRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Gestor que também atende: liga um cadastro de profissional ao mesmo usuário do gestor.
 *
 * <p>Na clínica pequena o dono costuma ser também o médico. Sem isto ele precisava de dois
 * logins (gestor para marcar consulta, clínico para atender), e o segundo nem era possível,
 * porque o login (CPF) é único. Com o profissional ligado ao usuário do gestor, a "Minha agenda"
 * (que busca consultas pelo usuário do profissional) e o atendimento passam a funcionar no
 * mesmo login, e ele aparece na lista de profissionais para marcar consulta.</p>
 *
 * <p>Regras: só o dono da conta (quem criou a organização) liga ou desliga, para si ou para
 * outro gestor; ligar ocupa uma vaga de profissional do plano; desligar só inativa o cadastro,
 * mantendo as consultas e prontuários já feitos.</p>
 */
@Service
@Slf4j
public class AtendimentoGestorService {

    private static final int TEMPO_CONSULTA_PADRAO = 30;
    private static final BigDecimal VALOR_CONSULTA_PADRAO = new BigDecimal("50.00");

    private final AdminOrganizacaoRepository adminOrganizacaoRepository;
    private final ProfissionalRepository profissionalRepository;
    private final TipoProfissionalRepository tipoProfissionalRepository;
    private final EnderecoRepository enderecoRepository;
    private final ProfissionalService profissionalService;
    private final LimitePlanoService limitePlanoService;
    private final TenantHelper tenantHelper;
    private final CacheEvictionService cacheEvictionService;
    private final EmailUnicoService emailUnicoService;
    private final ConsultaRepository consultaRepository;
    private final HistoricoDadosPessoaisService historicoDadosPessoaisService;

    public AtendimentoGestorService(AdminOrganizacaoRepository adminOrganizacaoRepository,
                                    ProfissionalRepository profissionalRepository,
                                    TipoProfissionalRepository tipoProfissionalRepository,
                                    EnderecoRepository enderecoRepository,
                                    ProfissionalService profissionalService,
                                    LimitePlanoService limitePlanoService,
                                    TenantHelper tenantHelper,
                                    CacheEvictionService cacheEvictionService,
                                    EmailUnicoService emailUnicoService,
                                    ConsultaRepository consultaRepository,
                                    HistoricoDadosPessoaisService historicoDadosPessoaisService) {
        this.adminOrganizacaoRepository = adminOrganizacaoRepository;
        this.profissionalRepository = profissionalRepository;
        this.tipoProfissionalRepository = tipoProfissionalRepository;
        this.enderecoRepository = enderecoRepository;
        this.profissionalService = profissionalService;
        this.limitePlanoService = limitePlanoService;
        this.tenantHelper = tenantHelper;
        this.cacheEvictionService = cacheEvictionService;
        this.emailUnicoService = emailUnicoService;
        this.consultaRepository = consultaRepository;
        this.historicoDadosPessoaisService = historicoDadosPessoaisService;
    }

    /**
     * Lista a situação do atendimento dos gestores. O dono vê todos e pode alterar; os demais
     * gestores veem só a própria linha, sem poder alterar.
     *
     * @return gestores e se o logado pode gerenciar
     */
    @RequiresTenant
    @Transactional(readOnly = true)
    public AtendimentoGestoresResponse listar() {
        Long orgId = tenantHelper.getCurrentTenantId();
        Long usuarioId = tenantHelper.getCurrentUserId();

        List<AdminOrganizacao> admins = adminOrganizacaoRepository.findByOrganizacao_IdWithUsuario(orgId);
        Long donoAdminId = donoAdminId(orgId);
        boolean dono = admins.stream().anyMatch(a -> a.getId().equals(donoAdminId) && pertenceAoUsuario(a, usuarioId));

        List<GestorAtendimentoResponse> gestores = admins.stream()
                .filter(a -> dono || pertenceAoUsuario(a, usuarioId))
                .map(a -> {
                    Profissional p = profissionalDoAdmin(a).orElse(null);
                    return GestorAtendimentoResponse.de(a, p, a.getId().equals(donoAdminId), consultasFuturas(p));
                })
                .toList();
        Long meuProfissionalId = admins.stream()
                .filter(a -> pertenceAoUsuario(a, usuarioId))
                .findFirst()
                .flatMap(this::profissionalDoAdmin)
                .filter(p -> p.getStatus() == StatusProfissional.ATIVO)
                .map(Profissional::getId)
                .orElse(null);
        return new AtendimentoGestoresResponse(dono, gestores, meuProfissionalId);
    }

    /**
     * Situação de atendimento do próprio usuário logado. O front consulta isto ao carregar e logo
     * depois de liberar ou desligar, em vez de depender do token do login.
     *
     * @return se atende, o id do cadastro de profissional e o tipo (MEDICO/DENTISTA)
     */
    @RequiresTenant
    @Transactional(readOnly = true)
    public MeuAtendimentoResponse meu() {
        Long usuarioId = tenantHelper.getCurrentUserId();
        return profissionalRepository.findByUsuarioIdWithRelations(usuarioId)
                .filter(p -> p.getStatus() == StatusProfissional.ATIVO)
                .map(p -> new MeuAtendimentoResponse(true, p.getId(), AutenticacaoService.descreverTipoProfissional(p)))
                .orElseGet(MeuAtendimentoResponse::naoAtende);
    }

    /**
     * Liga o atendimento do gestor (cria ou reativa o cadastro de profissional ligado ao usuário
     * dele) ou, se já estiver ligado, atualiza os dados clínicos.
     *
     * @param adminId id do cadastro de administrador do gestor
     * @param request dados clínicos
     * @return situação atualizada do gestor
     * @throws TenantAccessDeniedException se o logado não for o dono da conta
     * @throws IllegalArgumentException    se o gestor ou o tipo profissional não existirem
     * @throws IllegalStateException       se o gestor estiver bloqueado ou o e-mail dele já for de outra pessoa
     */
    @RequiresTenant
    @Transactional
    @CacheEvict(value = "profissionais-org", allEntries = true)
    public GestorAtendimentoResponse habilitar(Long adminId, HabilitarAtendimentoGestorRequest request) {
        Long orgId = tenantHelper.getCurrentTenantId();
        validarDono(orgId);
        AdminOrganizacao admin = buscarAdmin(adminId, orgId);
        Usuario usuario = admin.getUsuario();
        if (AdminOrganizacao.StatusAdmin.INATIVO.equals(admin.getStatus()) || !usuario.isEnabled()) {
            // Bloqueado não entra no sistema: ligar o atendimento só ocuparia vaga e o poria na
            // lista de marcar consulta sem ninguém para atender
            log.warn("gestor.atendimento negado motivo=GESTOR_BLOQUEADO adminId={} organizacaoId={}", adminId, orgId);
            throw new IllegalStateException("Desbloqueie o gestor antes de liberar o atendimento dele.");
        }
        if (admin.getEmail() != null && emailUnicoService.emailJaExisteParaOutroUsuario(admin.getEmail(), usuario.getId())) {
            // O cadastro clínico herda o e-mail do admin; repetido, quebraria a busca por e-mail
            throw new IllegalStateException("O e-mail deste gestor já é usado por outro cadastro. Troque o e-mail dele antes.");
        }

        TipoProfissional tipo = tipoProfissionalRepository.findByCodigo(request.tipoProfissional().trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("Tipo profissional inválido: " + request.tipoProfissional()));

        Optional<Profissional> existente = profissionalDoAdmin(admin);
        boolean estavaAtivo = existente.map(p -> p.getStatus() == StatusProfissional.ATIVO).orElse(false);
        if (!estavaAtivo) {
            // Ligar (ou religar) o atendimento ocupa uma vaga de profissional do plano
            limitePlanoService.validarLimiteProfissional(orgId);
        }

        Profissional profissional = existente.orElseGet(() -> novoProfissional(admin, usuario));
        // Foto de antes para o histórico; cadastro novo compara com um vazio
        Profissional antes = existente.map(SnapshotUtil::copiarSnapshot).orElseGet(Profissional::new);
        boolean mudouTipo = profissional.getTipoProfissional() != null
                && !profissional.getTipoProfissional().getId().equals(tipo.getId());
        profissional.setTipoProfissional(tipo);
        profissional.setRegistroConselho(request.registroConselho().trim());
        profissional.setCpf(resolverCpf(usuario, profissional.getCpf()));
        profissional.setNome(admin.getNome());
        profissional.setEmail(admin.getEmail());
        profissional.setTempoConsultaMinutos(request.tempoConsultaMinutos() != null
                ? request.tempoConsultaMinutos() : valorOu(profissional.getTempoConsultaMinutos(), TEMPO_CONSULTA_PADRAO));
        profissional.setValorConsulta(request.valorConsulta() != null
                ? request.valorConsulta() : valorOu(profissional.getValorConsulta(), VALOR_CONSULTA_PADRAO));
        if (request.especialidade() != null && !request.especialidade().isBlank()
                || profissional.getEspecialidades() == null || profissional.getEspecialidades().isEmpty() || mudouTipo) {
            // Sem especialidade no pedido, uma edição mantém a atual (como duração e valor)
            profissional.setEspecialidades(profissionalService.resolverEspecialidades(tipo, request.especialidade()));
        }
        profissional.setStatus(StatusProfissional.ATIVO);

        Profissional salvo = profissionalRepository.save(profissional);
        cacheEvictionService.evictPerfilEUsuariosAgrupados(usuario.getId(), orgId);
        registrarHistorico(salvo, antes);
        log.info("gestor.atendimento habilitar ok adminId={} profissionalId={} organizacaoId={} reativado={}",
                adminId, salvo.getId(), orgId, existente.isPresent() && !estavaAtivo);
        return GestorAtendimentoResponse.de(admin, salvo, admin.getId().equals(donoAdminId(orgId)), consultasFuturas(salvo));
    }

    /**
     * Desliga o atendimento do gestor: o cadastro de profissional fica inativo (libera a vaga do
     * plano e some da lista para marcar consulta), mas consultas e prontuários continuam.
     *
     * @param adminId id do cadastro de administrador do gestor
     * @return situação atualizada do gestor
     * @throws TenantAccessDeniedException se o logado não for o dono da conta
     * @throws IllegalArgumentException    se o gestor não existir na clínica
     */
    @RequiresTenant
    @Transactional
    @CacheEvict(value = "profissionais-org", allEntries = true)
    public GestorAtendimentoResponse desabilitar(Long adminId) {
        Long orgId = tenantHelper.getCurrentTenantId();
        validarDono(orgId);
        AdminOrganizacao admin = buscarAdmin(adminId, orgId);

        Optional<Profissional> existente = profissionalDoAdmin(admin);
        long futuras = consultasFuturas(existente.orElse(null));
        existente.ifPresent(p -> {
            Profissional antes = SnapshotUtil.copiarSnapshot(p);
            p.setStatus(StatusProfissional.INATIVO);
            registrarHistorico(profissionalRepository.save(p), antes);
        });
        cacheEvictionService.evictPerfilEUsuariosAgrupados(admin.getUsuario().getId(), orgId);
        log.info("gestor.atendimento desabilitar ok adminId={} organizacaoId={} tinhaCadastro={}",
                adminId, orgId, existente.isPresent());
        return GestorAtendimentoResponse.de(admin, existente.orElse(null), admin.getId().equals(donoAdminId(orgId)), futuras);
    }

    /**
     * Consultas ainda por acontecer (agendadas ou confirmadas) do profissional. Desligar o
     * atendimento não as cancela: a tela avisa antes para o dono remarcar ou cancelar.
     */
    private long consultasFuturas(Profissional profissional) {
        // Só quem atende tem consulta a perder ao desligar; evita uma contagem por gestor sem atendimento
        if (profissional == null || profissional.getId() == null || profissional.getStatus() != StatusProfissional.ATIVO) {
            return 0;
        }
        return consultaRepository.countByProfissional_IdAndDataHoraGreaterThanEqualAndStatusIn(
                profissional.getId(), LocalDateTime.now(FusoHorario.ZONA),
                List.of(StatusConsulta.AGENDADA, StatusConsulta.CONFIRMADA));
    }

    /**
     * Liberar, editar e desligar o atendimento ficam no histórico de alterações, como no cadastro
     * de clínico. Status, tipo e especialidade são ignorados pela comparação automática, então vão
     * explícitos: são justamente o que liga, desliga ou muda o atendimento.
     */
    private void registrarHistorico(Profissional depois, Profissional antes) {
        Long usuarioId = tenantHelper.getCurrentUserId();
        Long orgId = tenantHelper.getCurrentTenantId();
        historicoDadosPessoaisService.registrarAlteracoesDeObjeto(
                EntidadeTipo.PROFISSIONAL, depois.getId(), usuarioId, antes, depois);
        historicoDadosPessoaisService.registrarCampo(orgId, EntidadeTipo.PROFISSIONAL, depois.getId(), usuarioId,
                "status", antes.getStatus(), depois.getStatus());
        historicoDadosPessoaisService.registrarCampo(orgId, EntidadeTipo.PROFISSIONAL, depois.getId(), usuarioId,
                "tipoProfissional", codigoTipo(antes), codigoTipo(depois));
        historicoDadosPessoaisService.registrarCampo(orgId, EntidadeTipo.PROFISSIONAL, depois.getId(), usuarioId,
                "especialidade", especialidadePrincipal(antes), especialidadePrincipal(depois));
    }

    private static String codigoTipo(Profissional p) {
        return p.getTipoProfissional() != null ? p.getTipoProfissional().getCodigo() : null;
    }

    private static String especialidadePrincipal(Profissional p) {
        return p.getEspecialidades() == null ? null
                : p.getEspecialidades().stream().map(br.com.saudeConecta.domain.profissional.Especialidade::getNome)
                        .sorted().findFirst().orElse(null);
    }

    /** Id do cadastro de admin do dono da conta (o mesmo critério da validação), ou null. */
    private Long donoAdminId(Long orgId) {
        return adminOrganizacaoRepository.findOwnerByOrganizacaoId(orgId).map(AdminOrganizacao::getId).orElse(null);
    }

    /** Mesmo critério na tela e nas alterações: o dono registrado da organização é o logado. */
    private boolean isDono(Long orgId, Long usuarioId) {
        return adminOrganizacaoRepository.findOwnerByOrganizacaoId(orgId)
                .map(a -> pertenceAoUsuario(a, usuarioId))
                .orElse(false);
    }

    private void validarDono(Long orgId) {
        Long usuarioId = tenantHelper.getCurrentUserId();
        if (!isDono(orgId, usuarioId)) {
            log.warn("gestor.atendimento negado motivo=NAO_E_DONO usuarioId={} organizacaoId={}", usuarioId, orgId);
            throw new TenantAccessDeniedException(
                    "Acesso negado: só o responsável pela conta pode liberar o atendimento de um gestor");
        }
    }

    private AdminOrganizacao buscarAdmin(Long adminId, Long orgId) {
        AdminOrganizacao admin = adminOrganizacaoRepository.findByIdAndOrganizacao_Id(adminId, orgId)
                .orElseThrow(() -> new IllegalArgumentException("Gestor não encontrado"));
        if (admin.getUsuario() == null) {
            throw new IllegalArgumentException("Gestor sem usuário vinculado");
        }
        return admin;
    }

    private Optional<Profissional> profissionalDoAdmin(AdminOrganizacao admin) {
        if (admin.getUsuario() == null) {
            return Optional.empty();
        }
        return profissionalRepository.findByUsuarioIdWithRelations(admin.getUsuario().getId());
    }

    private Profissional novoProfissional(AdminOrganizacao admin, Usuario usuario) {
        Organizacao organizacao = admin.getOrganizacao();
        return Profissional.builder()
                .organizacao(organizacao)
                .usuario(usuario)
                .endereco(copiarEndereco(organizacao.getEndereco()))
                .build();
    }

    /**
     * Cópia do endereço da clínica: o profissional precisa do próprio registro, senão editar o
     * endereço dele mudaria o da organização.
     */
    private Endereco copiarEndereco(Endereco origem) {
        if (origem == null) {
            return null;
        }
        return enderecoRepository.save(Endereco.builder()
                .endNacionalidade(origem.getEndNacionalidade())
                .endUF(origem.getEndUF())
                .endMunicipio(origem.getEndMunicipio())
                .endBairro(origem.getEndBairro())
                .endCep(origem.getEndCep())
                .endRua(origem.getEndRua())
                .endNumero(origem.getEndNumero())
                .endComplemento(origem.getEndComplemento())
                .build());
    }

    /**
     * CPF do profissional: o próprio login quando é CPF (pessoa física). Com login CNPJ fica o que
     * já estava gravado, ou vazio: o CPF não é usado para entrar nem para atender (a coluna aceita
     * nulo e a unicidade por clínica ignora nulos).
     */
    private String resolverCpf(Usuario usuario, String cpfAtual) {
        String login = usuario.getLogin() != null ? usuario.getLogin().replaceAll("\\D", "") : "";
        return login.length() == 11 ? login : cpfAtual;
    }

    private static boolean pertenceAoUsuario(AdminOrganizacao admin, Long usuarioId) {
        return admin.getUsuario() != null && admin.getUsuario().getId().equals(usuarioId);
    }

    private static <T> T valorOu(T valor, T padrao) {
        return valor != null ? valor : padrao;
    }
}
