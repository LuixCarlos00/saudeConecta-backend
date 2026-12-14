package br.com.saudeConecta.application.organizacao.dto;

import java.util.List;

/**
 * Situação do atendimento dos gestores, para a tela de Configurações.
 *
 * @param podeGerenciar true só para o dono da conta, o único que liga ou desliga o atendimento
 * @param gestores      todos os gestores da clínica para o dono; só o próprio gestor para os demais
 * @param meuProfissionalId cadastro de profissional ATIVO do gestor logado (nulo se ele não atende);
 *                          a aba Planejamentos usa este id
 */
public record AtendimentoGestoresResponse(boolean podeGerenciar, List<GestorAtendimentoResponse> gestores,
                                          Long meuProfissionalId) {
}
