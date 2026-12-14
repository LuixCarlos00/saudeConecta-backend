package br.com.saudeConecta.domain.admin;

/**
 * Cargo do administrador da clínica.
 *
 * <p>Todo administrador tem o mesmo cargo, "Gestor", que é também o nome do perfil escolhido no
 * login (TipoUsuarioNovo.GESTOR). Antes o cadastro pedia um cargo (Responsável, Diretor(a),
 * Gerente...) e o login pedia um perfil, e as duas listas não batiam: quem se cadastrava como
 * "Diretor(a)" não achava essa opção no login. Por isso o cargo deixou de ser escolhido em
 * qualquer tela e o back grava sempre este valor; a coluna continua existindo só para exibição.</p>
 */
public final class CargoAdmin {

    /** Único cargo do administrador; igual ao rótulo do perfil GESTOR no login. */
    public static final String GESTOR = "Gestor";

    private CargoAdmin() {
    }
}
