package world.hv2.umami.services;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Turns a player UUID into a stable pseudonymous id: HMAC-SHA256 keyed with a per-server random
 * salt. Without the salt file the id can't be linked back to a UUID.
 */
public final class PlayerIdentity {

    static final int SALT_BYTES = 32;
    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;
    private final Map<UUID, String> cache = new ConcurrentHashMap<>();

    public PlayerIdentity(byte[] salt) {
        if (salt == null || salt.length < 16) {
            throw new IllegalArgumentException("salt must be at least 16 bytes");
        }
        this.key = new SecretKeySpec(salt.clone(), ALGORITHM);
    }

    public String anonymousId(UUID uuid) {
        return cache.computeIfAbsent(uuid, this::compute);
    }

    /** Drops the cached id for a player who left. */
    public void forget(UUID uuid) {
        cache.remove(uuid);
    }

    private String compute(UUID uuid) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest = mac.doFinal(uuid.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    /** Reads the salt file, or creates it with fresh random bytes (owner-only where supported). */
    public static byte[] loadOrCreateSalt(Path file, SecureRandom random) throws IOException {
        if (Files.exists(file)) {
            byte[] decoded = Base64.getDecoder().decode(Files.readString(file, StandardCharsets.US_ASCII).trim());
            if (decoded.length >= 16) {
                return decoded;
            }
            throw new IOException("privacy salt file is too short: " + file.getFileName());
        }
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, Base64.getEncoder().encodeToString(salt) + "\n",
                StandardCharsets.US_ASCII, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX file system; keep default permissions.
        }
        return salt;
    }
}
