package br.com.saudeConecta.presentation.controller.organizacao;

import br.com.saudeConecta.application.organizacao.AtendimentoGestorService;
import br.com.saudeConecta.application.organizacao.dto.AtendimentoGestoresResponse;
import br.com.saudeConecta.application.organizacao.dto.GestorAtendimentoResponse;
import br.com.saudeConecta.application.organizacao.dto.HabilitarAtendimentoGestorRequest;
import br.com.saudeConecta.application.organizacao.dto.MeuAtendimentoResponse;
import jakarta.validation.Valid;
import jdk.jfr.Description;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Gestor que também atende como clínico. Liberar e desligar são só do dono da conta (a regra
 * fica no serviço); os erros seguem o GlobalExceptionHandler (403, 400, 409).
 */
@RestController
@RequestMapping("/administrador/atendimento")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Description("Gestor que também atende: liberação feita pelo dono da conta em Configurações")
public class AtendimentoGestorController {

    private final AtendimentoGestorService atendimentoGestorService;

    @GetMapping
    @Description("Situação do atendimento dos gestores. Utilizado em: ConfiguracoesSistemaComponent (aba Atendimento)")
    public ResponseEntity<AtendimentoGestoresResponse> listar() {
        return ResponseEntity.ok(atendimentoGestorService.listar());
    }

    @GetMapping("/meu")
    @Description("Se o gestor logado atende (agenda própria e prontuário). Utilizado em: AtendimentoProprioService")
    public ResponseEntity<MeuAtendimentoResponse> meu() {
        return ResponseEntity.ok(atendimentoGestorService.meu());
    }

    @PutMapping("/{adminId}")
    @Description("Libera ou atualiza o atendimento de um gestor. Utilizado em: ConfiguracoesSistemaComponent")
    public ResponseEntity<GestorAtendimentoResponse> habilitar(@PathVariable Long adminId,
                                                               @RequestBody @Valid HabilitarAtendimentoGestorRequest request) {
        return ResponseEntity.ok(atendimentoGestorService.habilitar(adminId, request));
    }

    @DeleteMapping("/{adminId}")
    @Description("Desliga o atendimento de um gestor (consultas já feitas continuam). Utilizado em: ConfiguracoesSistemaComponent")
    public ResponseEntity<GestorAtendimentoResponse> desabilitar(@PathVariable Long adminId) {
        return ResponseEntity.ok(atendimentoGestorService.desabilitar(adminId));
    }
}
