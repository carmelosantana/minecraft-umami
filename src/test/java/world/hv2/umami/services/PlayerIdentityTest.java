package world.hv2.umami.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerIdentityTest {

    private static final UUID PLAYER = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void idIsStableKeyedAndNotTheUuid() {
        byte[] saltA = new byte[32];
        byte[] saltB = new byte[32];
        Arrays.fill(saltB, (byte) 1);

        String a1 = new PlayerIdentity(saltA).anonymousId(PLAYER);
        String a2 = new PlayerIdentity(saltA).anonymousId(PLAYER);
        String b = new PlayerIdentity(saltB).anonymousId(PLAYER);

        assertEquals(a1, a2);
        assertNotEquals(a1, b, "a different server salt must give a different id");
        assertTrue(a1.matches("[0-9a-f]{32}"));
        assertNotEquals(String.valueOf(PLAYER.toString().hashCode()), a1);
    }

    @Test
    void saltIsCreatedOnceAndReused(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("sub").resolve("privacy-salt.key");
        byte[] first = PlayerIdentity.loadOrCreateSalt(file, new SecureRandom());
        assertTrue(Files.exists(file));
        assertEquals(PlayerIdentity.SALT_BYTES, first.length);

        byte[] second = PlayerIdentity.loadOrCreateSalt(file, new SecureRandom());
        assertArrayEquals(first, second);
    }
}
