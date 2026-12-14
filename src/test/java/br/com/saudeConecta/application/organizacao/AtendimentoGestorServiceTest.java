package br.com.saudeConecta.application.organizacao;

import br.com.saudeConecta.application.assinatura.LimitePlanoService;
import br.com.saudeConecta.application.cache.CacheEvictionService;
import br.com.saudeConecta.application.exception.LimitePlanoException;
import br.com.saudeConecta.application.organizacao.dto.AtendimentoGestoresResponse;
import br.com.saudeConecta.application.organizacao.dto.GestorAtendimentoResponse;
import br.com.saudeConecta.application.organizacao.dto.HabilitarAtendimentoGestorRequest;
import br.com.saudeConecta.application.organizacao.dto.MeuAtendimentoResponse;
import br.com.saudeConecta.application.profissional.ProfissionalService;
import br.com.saudeConecta.config.tenant.TenantAccessDeniedException;
import br.com.saudeConecta.config.tenant.TenantHelper;
import br.com.saudeConecta.domain.admin.AdminOrganizacao;
import br.com.saudeConecta.domain.endereco.Endereco;
import br.com.saudeConecta.domain.organizacao.Organizacao;
import br.com.saudeConecta.domain.profissional.Profissional;
import br.com.saudeConecta.domain.profissional.StatusProfissional;
import br.com.saudeConecta.domain.profissional.TipoProfissional;
import br.com.saudeConecta.domain.usuario.TipoUsuarioNovo;
import br.com.saudeConecta.domain.usuario.Usuario;
import br.com.saudeConecta.infrastructure.persistence.repository.AdminOrganizacaoRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.EnderecoRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.ProfissionalRepository;
import br.com.saudeConecta.infrastructure.persistence.repository.TipoProfissionalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AtendimentoGestorService - gestor que também atende")
class AtendimentoGestorServiceTest {

    private static final Long ORG_ID = 1L;
    private static final Long USUARIO_DONO = 100L;
    private static final Long USUARIO_OUTRO = 200L;

    @Mock private AdminOrganizacaoRepository adminOrganizacaoRepository;
    @Mock private ProfissionalRepository profissionalRepository;
    @Mock private TipoProfissionalRepository tipoProfissionalRepository;
    @Mock private EnderecoRepository enderecoRepository;
    @Mock private ProfissionalService profissionalService;
    @Mock private LimitePlanoService limitePlanoService;
    @Mock private TenantHelper tenantHelper;
    @Mock private CacheEvictionService cacheEvictionService;
    @Mock private br.com.saudeConecta.application.usuario.EmailUnicoService emailUnicoService;
    @Mock private br.com.saudeConecta.infrastructure.persistence.repository.ConsultaRepository consultaRepository;
    @Mock private br.com.saudeConecta.application.historico.HistoricoDadosPessoaisService historicoDadosPessoaisService;

    @InjectMocks private AtendimentoGestorService service;

    private AdminOrganizacao dono;
    private AdminOrganizacao outroGestor;
    private TipoProfissional medico;

    @BeforeEach
    void setUp() {
        Endereco enderecoOrg = Endereco.builder().endCep("01310100").endUF("SP").endMunicipio("São Paulo").build();
        Organizacao organizacao = Organizacao.builder().nome("Clínica").endereco(enderecoOrg).build();
        organizacao.setId(ORG_ID);

        dono = admin(10L, USUARIO_DONO, "12345678900", true, organizacao);
        outroGestor = admin(20L, USUARIO_OUTRO, "12345678000190", false, organizacao);
        medico = TipoProfissional.builder().id(1L).codigo("MEDICO").build();

        lenient().when(tenantHelper.getCurrentTenantId()).thenReturn(ORG_ID);
        lenient().when(adminOrganizacaoRepository.findOwnerByOrganizacaoId(ORG_ID)).thenReturn(Optional.of(dono));
        lenient().when(adminOrganizacaoRepository.findByIdAndOrganizacao_Id(10L, ORG_ID)).thenReturn(Optional.of(dono));
        lenient().when(adminOrganizacaoRepository.findByIdAndOrganizacao_Id(20L, ORG_ID)).thenReturn(Optional.of(outroGestor));
        lenient().when(tipoProfissionalRepository.findByCodigo("MEDICO")).thenReturn(Optional.of(medico));
        lenient().when(profissionalService.resolverEspecialidades(any(), any())).thenReturn(new HashSet<>());
        lenient().when(profissionalRepository.save(any(Profissional.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(enderecoRepository.save(any(Endereco.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static AdminOrganizacao admin(Long id, Long usuarioId, String login, boolean owner, Organizacao org) {
        Usuario usuario = Usuario.builder().id(usuarioId).login(login).tipoUsuarioNovo(TipoUsuarioNovo.GESTOR)
                .status(br.com.saudeConecta.domain.usuario.StatusUsuario.ATIVO).build();
        AdminOrganizacao a = AdminOrganizacao.builder().organizacao(org).usuario(usuario)
                .nome("Gestor " + id).email("g" + id + "@c.com").isOwner(owner).build();
        a.setId(id);
        return a;
    }

    private static HabilitarAtendimentoGestorRequest request() {
        return new HabilitarAtendimentoGestorRequest("medico", "Clínica Geral", "CRM-123", 40, new BigDecimal("150.00"));
    }

    @Test
    @DisplayName("Dono libera o próprio atendimento: profissional ligado ao mesmo usuário, CPF do login e endereço copiado")
    void donoHabilitaASiMesmo() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.empty());

        GestorAtendimentoResponse r = service.habilitar(10L, request());

        ArgumentCaptor<Profissional> salvo = ArgumentCaptor.forClass(Profissional.class);
        verify(profissionalRepository).save(salvo.capture());
        Profissional p = salvo.getValue();
        assertThat(p.getUsuario()).isSameAs(dono.getUsuario());
        assertThat(p.getCpf()).isEqualTo("12345678900");
        assertThat(p.getNome()).isEqualTo("Gestor 10");
        assertThat(p.getEmail()).isEqualTo("g10@c.com");
        assertThat(p.getTipoProfissional()).isSameAs(medico);
        assertThat(p.getRegistroConselho()).isEqualTo("CRM-123");
        assertThat(p.getTempoConsultaMinutos()).isEqualTo(40);
        assertThat(p.getStatus()).isEqualTo(StatusProfissional.ATIVO);
        assertThat(p.getEndereco()).isNotSameAs(dono.getOrganizacao().getEndereco());
        assertThat(p.getEndereco().getEndCep()).isEqualTo("01310100");
        assertThat(r.atende()).isTrue();
        verify(limitePlanoService).validarLimiteProfissional(ORG_ID);
        verify(cacheEvictionService).evictPerfilEUsuariosAgrupados(USUARIO_DONO, ORG_ID);
    }

    @Test
    @DisplayName("Gestor que não é o dono não pode liberar atendimento, nem o próprio")
    void naoDonoRecebe403() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_OUTRO);

        assertThatThrownBy(() -> service.habilitar(20L, request()))
                .isInstanceOf(TenantAccessDeniedException.class);
        assertThatThrownBy(() -> service.desabilitar(20L))
                .isInstanceOf(TenantAccessDeniedException.class);
        verify(profissionalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Login CNPJ libera sem pedir CPF: o cadastro de profissional fica sem CPF")
    void loginCnpjNaoPedeCpf() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_OUTRO)).thenReturn(Optional.empty());

        GestorAtendimentoResponse r = service.habilitar(20L, request());

        ArgumentCaptor<Profissional> salvo = ArgumentCaptor.forClass(Profissional.class);
        verify(profissionalRepository).save(salvo.capture());
        assertThat(r.atende()).isTrue();
        assertThat(salvo.getValue().getCpf()).isNull();
    }

    @Test
    @DisplayName("meu(): gestor com atendimento ATIVO recebe atende=true, id e tipo; INATIVO ou sem cadastro, false")
    void meuAtendimento() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional ativo = Profissional.builder().tipoProfissional(medico).status(StatusProfissional.ATIVO).build();
        ativo.setId(77L);
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));

        MeuAtendimentoResponse r = service.meu();
        assertThat(r.atende()).isTrue();
        assertThat(r.profissionalId()).isEqualTo(77L);
        assertThat(r.tipoProfissional()).isNotBlank();

        ativo.setStatus(StatusProfissional.INATIVO);
        assertThat(service.meu().atende()).isFalse();

        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.empty());
        assertThat(service.meu()).isEqualTo(MeuAtendimentoResponse.naoAtende());
    }

    @Test
    @DisplayName("Plano cheio impede liberar o atendimento")
    void limiteDoPlano() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.empty());
        doThrow(new LimitePlanoException("PROFISSIONAL", 1, 1L)).when(limitePlanoService).validarLimiteProfissional(ORG_ID);

        assertThatThrownBy(() -> service.habilitar(10L, request())).isInstanceOf(LimitePlanoException.class);
        verify(profissionalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Já ativo: atualiza os dados sem consumir outra vaga do plano")
    void atualizarNaoConsomeVaga() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional ativo = Profissional.builder().usuario(dono.getUsuario()).status(StatusProfissional.ATIVO)
                .cpf("12345678900").tempoConsultaMinutos(30).especialidades(new HashSet<>()).build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));

        service.habilitar(10L, request());

        verify(limitePlanoService, never()).validarLimiteProfissional(any());
        assertThat(ativo.getTempoConsultaMinutos()).isEqualTo(40);
    }

    @Test
    @DisplayName("Desligar só inativa o cadastro (consultas e prontuários continuam)")
    void desabilitarInativa() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional ativo = Profissional.builder().usuario(dono.getUsuario()).status(StatusProfissional.ATIVO)
                .especialidades(new HashSet<>()).build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));

        GestorAtendimentoResponse r = service.desabilitar(10L);

        assertThat(ativo.getStatus()).isEqualTo(StatusProfissional.INATIVO);
        assertThat(r.atende()).isFalse();
        verify(profissionalRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Religar cadastro inativo consome vaga de novo")
    void religarConsomeVaga() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional inativo = Profissional.builder().usuario(dono.getUsuario()).status(StatusProfissional.INATIVO)
                .cpf("12345678900").especialidades(new HashSet<>()).build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(inativo));

        service.habilitar(10L, request());

        verify(limitePlanoService).validarLimiteProfissional(ORG_ID);
        assertThat(inativo.getStatus()).isEqualTo(StatusProfissional.ATIVO);
    }

    @Test
    @DisplayName("Tipo profissional inexistente é recusado")
    void tipoInvalido() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(tipoProfissionalRepository.findByCodigo(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.habilitar(10L,
                new HabilitarAtendimentoGestorRequest("XPTO", null, "1", null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Dono vê todos os gestores e pode gerenciar; os demais veem só a si mesmos")
    void listarPorPapel() {
        when(adminOrganizacaoRepository.findByOrganizacao_IdWithUsuario(ORG_ID)).thenReturn(List.of(dono, outroGestor));
        lenient().when(profissionalRepository.findByUsuarioIdWithRelations(any())).thenReturn(Optional.empty());

        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        AtendimentoGestoresResponse doDono = service.listar();
        assertThat(doDono.podeGerenciar()).isTrue();
        assertThat(doDono.gestores()).hasSize(2);

        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_OUTRO);
        AtendimentoGestoresResponse doOutro = service.listar();
        assertThat(doOutro.podeGerenciar()).isFalse();
        assertThat(doOutro.gestores()).extracting(GestorAtendimentoResponse::adminId).containsExactly(20L);
        assertThat(doOutro.meuProfissionalId()).isNull();
    }

    @Test
    @DisplayName("listar(): gestor com atendimento ativo recebe o próprio profissionalId; inativo, nulo")
    void listarMeuProfissionalId() {
        when(adminOrganizacaoRepository.findByOrganizacao_IdWithUsuario(ORG_ID)).thenReturn(List.of(dono, outroGestor));
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional p = Profissional.builder().tipoProfissional(medico).status(StatusProfissional.ATIVO).build();
        p.setId(55L);
        lenient().when(profissionalRepository.findByUsuarioIdWithRelations(any())).thenReturn(Optional.empty());
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(p));

        assertThat(service.listar().meuProfissionalId()).isEqualTo(55L);

        p.setStatus(StatusProfissional.INATIVO);
        assertThat(service.listar().meuProfissionalId()).isNull();
    }

    @Test
    @DisplayName("Sem duração e valor no pedido: usa 30 min e R$ 50,00 num cadastro novo")
    void valoresPadrao() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.empty());

        service.habilitar(10L, new HabilitarAtendimentoGestorRequest("MEDICO", null, "CRM-1", null, null));

        ArgumentCaptor<Profissional> salvo = ArgumentCaptor.forClass(Profissional.class);
        verify(profissionalRepository).save(salvo.capture());
        assertThat(salvo.getValue().getTempoConsultaMinutos()).isEqualTo(30);
        assertThat(salvo.getValue().getValorConsulta()).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Gestor bloqueado não pode ter o atendimento liberado (ocuparia vaga sem poder atender)")
    void gestorBloqueadoNaoLibera() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        outroGestor.setStatus(AdminOrganizacao.StatusAdmin.INATIVO);

        assertThatThrownBy(() -> service.habilitar(20L, request()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Desbloqueie");
        verify(profissionalRepository, never()).save(any());
        verify(limitePlanoService, never()).validarLimiteProfissional(any());
    }

    @Test
    @DisplayName("E-mail do gestor já usado por outra pessoa: recusa antes de criar o cadastro clínico")
    void emailRepetidoNaoLibera() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(emailUnicoService.emailJaExisteParaOutroUsuario("g20@c.com", USUARIO_OUTRO)).thenReturn(true);

        assertThatThrownBy(() -> service.habilitar(20L, request()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("e-mail");
        verify(profissionalRepository, never()).save(any());
    }

    @Test
    @DisplayName("Editar sem especialidade mantém a atual; e limpa a lista de profissionais do cache")
    void editarSemEspecialidadeMantem() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        java.util.Set<br.com.saudeConecta.domain.profissional.Especialidade> atuais =
                new HashSet<>(java.util.List.of(br.com.saudeConecta.domain.profissional.Especialidade.builder().id(3L).nome("Dermatologia").build()));
        Profissional ativo = Profissional.builder().usuario(dono.getUsuario()).status(StatusProfissional.ATIVO)
                .tipoProfissional(medico).especialidades(atuais).build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));

        service.habilitar(10L, new HabilitarAtendimentoGestorRequest("MEDICO", "  ", "CRM-2", null, null));

        assertThat(ativo.getEspecialidades()).isSameAs(atuais);
        verify(profissionalService, never()).resolverEspecialidades(any(), any());
    }

    @Test
    @DisplayName("Trocar Médico para Dentista sem especialidade: troca a especialidade (não fica a de médico)")
    void trocarTipoRefazEspecialidade() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        br.com.saudeConecta.domain.profissional.TipoProfissional dentista =
                br.com.saudeConecta.domain.profissional.TipoProfissional.builder().id(2L).codigo("DENTISTA").build();
        when(tipoProfissionalRepository.findByCodigo("DENTISTA")).thenReturn(Optional.of(dentista));
        Profissional ativo = Profissional.builder().id(5L).usuario(dono.getUsuario()).status(StatusProfissional.ATIVO)
                .tipoProfissional(medico).especialidades(new HashSet<>(java.util.List.of(
                        br.com.saudeConecta.domain.profissional.Especialidade.builder().id(3L).nome("Cardiologia").build())))
                .build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));

        service.habilitar(10L, new HabilitarAtendimentoGestorRequest("DENTISTA", null, "CRO-1", null, null));

        verify(profissionalService).resolverEspecialidades(dentista, null);
    }

    @Test
    @DisplayName("Liberar e desligar ficam no histórico de alterações; a linha traz as consultas futuras")
    void historicoEConsultasFuturas() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        Profissional ativo = Profissional.builder().id(5L).usuario(dono.getUsuario()).status(StatusProfissional.ATIVO)
                .tipoProfissional(medico).build();
        when(profissionalRepository.findByUsuarioIdWithRelations(USUARIO_DONO)).thenReturn(Optional.of(ativo));
        when(consultaRepository.countByProfissional_IdAndDataHoraGreaterThanEqualAndStatusIn(eq(5L), any(), any()))
                .thenReturn(3L);

        GestorAtendimentoResponse r = service.desabilitar(10L);

        assertThat(r.consultasFuturas()).isEqualTo(3L);
        verify(historicoDadosPessoaisService).registrarAlteracoesDeObjeto(
                eq(br.com.saudeConecta.domain.historicodadospessoais.EntidadeTipo.PROFISSIONAL), eq(5L), eq(USUARIO_DONO),
                argThat(antes -> ((Profissional) antes).getStatus() == StatusProfissional.ATIVO), same(ativo));
        // status é ignorado na comparação automática: vai explícito
        verify(historicoDadosPessoaisService).registrarCampo(ORG_ID,
                br.com.saudeConecta.domain.historicodadospessoais.EntidadeTipo.PROFISSIONAL, 5L, USUARIO_DONO,
                "status", StatusProfissional.ATIVO, StatusProfissional.INATIVO);
    }

    @Test
    @DisplayName("Marca de dono na tela segue o mesmo critério da validação (dois is_owner legados)")
    void donoUnicoNaTela() {
        outroGestor.setIsOwner(true);
        when(adminOrganizacaoRepository.findByOrganizacao_IdWithUsuario(ORG_ID)).thenReturn(List.of(dono, outroGestor));
        lenient().when(profissionalRepository.findByUsuarioIdWithRelations(any())).thenReturn(Optional.empty());

        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_OUTRO);
        AtendimentoGestoresResponse r = service.listar();

        assertThat(r.podeGerenciar()).isFalse();
        assertThat(r.gestores()).extracting(GestorAtendimentoResponse::dono).containsExactly(false);
    }

    @Test
    @DisplayName("Gestor de outra clínica não é encontrado")
    void gestorDeOutraClinica() {
        when(tenantHelper.getCurrentUserId()).thenReturn(USUARIO_DONO);
        when(adminOrganizacaoRepository.findByIdAndOrganizacao_Id(eq(99L), eq(ORG_ID))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.habilitar(99L, request())).isInstanceOf(IllegalArgumentException.class);
    }
}
