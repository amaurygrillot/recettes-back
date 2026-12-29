package ilenreste.unpeu.recettesback.services.users;

/**
 * What comes with a dangerous action to prove that the administrator is there, and not only their token.
 *
 * @param code    the code of the {@code X-Two-Factor-Code} header, null without one
 * @param codeless whether the way the action came needs none
 */
public record AdminProof(String code, boolean codeless) {

    /** From the site: a fresh code, once the administrator has a second factor. */
    public static AdminProof code(String code) {
        return new AdminProof(code, false);
    }

    /** From an MCP client, where nobody is there to type one (docs/mcp-server.md). */
    public static AdminProof mcpClient() {
        return new AdminProof(null, true);
    }

    @Override
    public String toString() {
        return "AdminProof[hidden]";
    }
}
