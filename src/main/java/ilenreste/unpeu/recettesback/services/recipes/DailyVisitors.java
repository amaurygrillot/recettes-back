package ilenreste.unpeu.recettesback.services.recipes;

import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

/**
 * Who has already been counted today, <strong>in memory only</strong>. An address is kept as a hash salted with a value
 * drawn for the day; both are forgotten when the day changes or the application stops, so nobody can be followed from
 * one day to the next. See docs/visits.md.
 */
@Log4j2
@Component
public class DailyVisitors {

    /** Bounds the memory: beyond it, whoever is new today is not counted. Some 15 MB, for a family's site. */
    static final int MAX_ENTRIES = 100_000;

    /** What one household is given in IPv6: its devices change the rest of their address by themselves. */
    private static final int IPV6_NETWORK_BYTES = 8;

    private final SecureRandom random = new SecureRandom();
    private final Set<String> seen = new HashSet<>();
    private final byte[] salt = new byte[16];
    private LocalDate day;

    /**
     * Whether this address is seen on this page for the first time today. From then on it no longer is.
     *
     * @param page what is visited: the site, or one recipe
     */
    public synchronized boolean isFirstVisit(LocalDate today, String address, String page) {
        if (!today.equals(day)) {
            startDay(today);
        }
        if (seen.size() >= MAX_ENTRIES) {
            return false;
        }
        boolean first = seen.add(hash(address, page));
        if (first && seen.size() == MAX_ENTRIES) {
            log.warn("{} visits seen on {}: the next ones are not counted", MAX_ENTRIES, today);
        }
        return first;
    }

    private void startDay(LocalDate today) {
        day = today;
        seen.clear();
        random.nextBytes(salt);
    }

    private String hash(String address, String page) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            digest.update(network(address));
            digest.update(page.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Every Java platform has SHA-256", exception);
        }
    }

    private static byte[] network(String address) {
        try {
            InetAddress parsed = InetAddress.ofLiteral(address);
            byte[] bytes = parsed.getAddress();
            return parsed instanceof Inet6Address ? Arrays.copyOf(bytes, IPV6_NETWORK_BYTES) : bytes;
        } catch (IllegalArgumentException notAnAddress) {
            return address.getBytes(StandardCharsets.UTF_8);
        }
    }
}
