package ilenreste.unpeu.recettesback.services.users;

/**
 * What a token that is not a login may be used for, and only that. Such a token names an account whose password was
 * right and whose login is not finished: {@code JwtAuthenticationFilter} refuses it everywhere else.
 */
public enum TokenPurpose {
    /** To be sent with a code to {@code POST /auth/login/code}; never accepted as a bearer token. */
    TWO_FACTOR_LOGIN,
    /** A bearer token for {@code /users/two-factor/setup} alone. */
    TWO_FACTOR_SETUP
}
