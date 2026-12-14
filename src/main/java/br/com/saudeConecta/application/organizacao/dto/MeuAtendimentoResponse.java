package br.com.saudeConecta.application.organizacao.dto;

/**
 * Situação de atendimento do gestor logado, lida pelo front a cada carga do app e logo depois
 * de liberar ou desligar: assim o menu e o botão "Iniciar" mudam na hora, sem sair e entrar.
 *
 * @param atende           se o gestor tem cadastro de profissional ATIVO
 * @param profissionalId   id desse cadastro (null quando não atende)
 * @param tipoProfissional MEDICO, DENTISTA ou o código do tipo (null quando não atende)
 */
public record MeuAtendimentoResponse(boolean atende, Long profissionalId, String tipoProfissional) {

    /** Gestor sem atendimento liberado. */
    public static MeuAtendimentoResponse naoAtende() {
        return new MeuAtendimentoResponse(false, null, null);
    }
}
