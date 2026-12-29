package ilenreste.unpeu.recettesback.services.users;

import java.time.Instant;
import java.util.List;

/**
 * How far a setup has got. It travels encrypted between the steps instead of being stored, so that a setup left
 * unfinished leaves nothing behind.
 *
 * @param secret             the new secret
 * @param replaces           the encrypted secret that was active at the start, null if none: a setup only completes
 *                           over what it started from, so it completes once
 * @param expiresAt          after which it is refused
 * @param verifiedStep       the step of the phone's first code, null before it was given
 * @param recoveryCodeHashes the codes shown to the member, null before
 */
record TwoFactorSetupState(byte[] secret, String replaces, Instant expiresAt, Long verifiedStep,
                           List<String> recoveryCodeHashes) {

    TwoFactorSetupState verified(long step, List<String> hashes) {
        return new TwoFactorSetupState(secret, replaces, expiresAt, step, hashes);
    }

    boolean isVerified() {
        return verifiedStep != null;
    }
}
