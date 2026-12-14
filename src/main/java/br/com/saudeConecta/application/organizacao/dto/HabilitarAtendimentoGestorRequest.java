package br.com.saudeConecta.application.organizacao.dto;

import br.com.saudeConecta.config.web.SafeInput;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Dados clínicos para o gestor também atender (ter agenda e fazer consultas com o mesmo login).
 * Nome e e-mail vêm do cadastro do gestor; aqui entra só o que o cadastro de admin não tem.
 *
 * @param tipoProfissional     código do tipo (MEDICO, DENTISTA...)
 * @param especialidade        nome da especialidade (opcional; criada se não existir)
 * @param registroConselho     registro no conselho (CRM, CRO...)
 * @param tempoConsultaMinutos duração padrão da consulta (opcional, padrão 30)
 * @param valorConsulta        valor padrão da consulta (opcional)
 */
public record HabilitarAtendimentoGestorRequest(

    @NotBlank(message = "Tipo profissional é obrigatório")
    @Size(max = 20, message = "Tipo profissional deve ter no máximo 20 caracteres")
    String tipoProfissional,

    @Size(max = 100, message = "Especialidade deve ter no máximo 100 caracteres")
    @SafeInput
    String especialidade,

    @NotBlank(message = "Registro no conselho é obrigatório")
    @Size(max = 20, message = "Registro deve ter no máximo 20 caracteres")
    @SafeInput
    String registroConselho,

    @Min(value = 5, message = "Tempo de consulta deve ser de no mínimo 5 minutos")
    @Max(value = 480, message = "Tempo de consulta deve ser de no máximo 480 minutos")
    Integer tempoConsultaMinutos,

    @DecimalMin(value = "0.0", message = "Valor da consulta não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "Valor da consulta inválido (até 8 dígitos e 2 casas decimais)")
    BigDecimal valorConsulta
) {}
