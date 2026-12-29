package ilenreste.unpeu.recettesback.services.users;

/**
 * What changed on an account, for the notice its holder is sent (security audit SEC-030, docs/account-notices.md).
 */
public enum AccountChange {
    /** In the account page, with the current password. */
    PASSWORD,
    EMAIL,
    USERNAME,
    /** Through the « forgotten password » link. */
    PASSWORD_RESET,
    TWO_FACTOR_ENABLED,
    TWO_FACTOR_DISABLED,
    /** By an administrator, for a lost phone. */
    TWO_FACTOR_RESET,
    /** Another phone gives the codes now. */
    TWO_FACTOR_PHONE
}
