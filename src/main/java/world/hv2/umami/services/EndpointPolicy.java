package world.hv2.umami.services;

import java.net.URI;
import java.util.Locale;

/**
 * Decides whether an Umami endpoint may receive analytics (and the bearer key).
 *
 * <p>HTTPS is always allowed. Plain HTTP is allowed only for loopback and private-LAN hosts
 * given as {@code localhost} or a literal IP, so a key never crosses the internet in clear text.
 * Hostnames are not resolved: resolving would let DNS decide the policy.
 */
public final class EndpointPolicy {

    public enum Verdict {
        /** HTTPS endpoint. */
        ALLOWED,
        /** Plain HTTP to a loopback or private-LAN host; allowed with a warning. */
        ALLOWED_PLAINTEXT_LAN,
        /** Anything else; analytics stay off. */
        REJECTED
    }

    private EndpointPolicy() {
    }

    public static Verdict check(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return Verdict.REJECTED;
        }
        URI uri;
        try {
            uri = new URI(endpoint.trim());
        } catch (Exception e) {
            return Verdict.REJECTED;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (host == null || host.isBlank() || uri.getUserInfo() != null) {
            return Verdict.REJECTED;
        }
        if (scheme.equals("https")) {
            return Verdict.ALLOWED;
        }
        if (scheme.equals("http") && isLoopbackOrPrivate(host)) {
            return Verdict.ALLOWED_PLAINTEXT_LAN;
        }
        return Verdict.REJECTED;
    }

    static boolean isLoopbackOrPrivate(String rawHost) {
        String host = rawHost.toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        if (host.equals("localhost")) {
            return true;
        }
        if (host.equals("::1") || host.equals("0:0:0:0:0:0:0:1")) {
            return true;
        }
        int[] octets = parseIpv4(host);
        if (octets == null) {
            return false;
        }
        int a = octets[0];
        int b = octets[1];
        return a == 127
                || a == 10
                || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && b == 168);
    }

    private static int[] parseIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            String p = parts[i];
            if (p.isEmpty() || p.length() > 3) {
                return null;
            }
            for (int c = 0; c < p.length(); c++) {
                if (!Character.isDigit(p.charAt(c))) {
                    return null;
                }
            }
            int v = Integer.parseInt(p);
            if (v > 255) {
                return null;
            }
            out[i] = v;
        }
        return out;
    }
}
