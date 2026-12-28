package ilenreste.unpeu.recettesback.validation;

/**
 * The rules a new password must meet, at registration, in the account page and at a reset (security audit SEC-013,
 * docs/password-policy.md). Existing passwords are not checked again: a member keeps theirs until they change it.
 */
public final class PasswordPolicy {

    /** ASVS 2.1.1. Counted in UTF-16 units, as {@code @Size} counts. */
    public static final int MIN_LENGTH = 12;

    /** ASVS 2.1.2 asks to allow at least 64; the byte limit below is what binds first. */
    public static final int MAX_LENGTH = 128;

    /**
     * BCrypt reads at most 72 bytes, and Spring Security's encoder refuses a longer password with an exception (a 500)
     * rather than cutting it. Counted in UTF-8, so « é » counts two: 72 ASCII characters, 36 accented ones.
     */
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {
    }
}
