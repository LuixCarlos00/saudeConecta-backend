package br.com.saudeConecta.application.organizacao.dto;

import br.com.saudeConecta.domain.admin.AdminOrganizacao;
import br.com.saudeConecta.domain.profissional.Especialidade;
import br.com.saudeConecta.domain.profissional.Profissional;
import br.com.saudeConecta.domain.profissional.StatusProfissional;

import java.math.BigDecimal;

/**
 * Um gestor da clínica e a situação do atendimento dele (se também atende como clínico).
 *
 * @param adminId              id do cadastro de administrador
 * @param nome                 nome do gestor
 * @param dono                 se é o dono da conta (quem criou a organização)
 * @param atende               se o atendimento está ativo
 * @param profissionalId       id do cadastro de profissional (nulo se nunca atendeu)
 * @param tipoProfissional     código do tipo (MEDICO, DENTISTA...)
 * @param especialidade        nome da especialidade principal
 * @param registroConselho     registro no conselho
 * @param tempoConsultaMinutos duração padrão da consulta
 * @param valorConsulta        valor padrão da consulta
 * @param consultasFuturas     consultas marcadas (agendadas ou confirmadas) dele a partir de agora
 */
public record GestorAtendimentoResponse(
    Long adminId,
    String nome,
    boolean dono,
    boolean atende,
    Long profissionalId,
    String tipoProfissional,
    String especialidade,
    String registroConselho,
    Integer tempoConsultaMinutos,
    BigDecimal valorConsulta,
    long consultasFuturas
) {

    /**
     * Monta a linha do gestor.
     *
     * @param admin            cadastro de administrador
     * @param profissional     cadastro de profissional ligado ao mesmo usuário, ou nulo
     * @param dono             se este gestor é o dono da conta
     * @param consultasFuturas consultas marcadas dele a partir de agora
     * @return resposta para a tela de Configurações
     */
    public static GestorAtendimentoResponse de(AdminOrganizacao admin, Profissional profissional, boolean dono,
                                               long consultasFuturas) {
        boolean atende = profissional != null && profissional.getStatus() == StatusProfissional.ATIVO;
        return new GestorAtendimentoResponse(
                admin.getId(),
                admin.getNome(),
                dono,
                atende,
                profissional != null ? profissional.getId() : null,
                profissional != null && profissional.getTipoProfissional() != null
                        ? profissional.getTipoProfissional().getCodigo() : null,
                profissional != null ? profissional.getEspecialidades().stream()
                        .map(Especialidade::getNome).findFirst().orElse(null) : null,
                profissional != null ? profissional.getRegistroConselho() : null,
                profissional != null ? profissional.getTempoConsultaMinutos() : null,
                profissional != null ? profissional.getValorConsulta() : null,
                consultasFuturas);
    }
}
