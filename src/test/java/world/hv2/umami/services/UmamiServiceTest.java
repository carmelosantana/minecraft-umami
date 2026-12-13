package world.hv2.umami.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import world.hv2.umami.config.ConfigManager;

class UmamiServiceTest {

    private static final UUID ID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private ConfigManager config;
    private Player player;
    private final List<String[]> sent = new CopyOnWriteArrayList<>();
    private UmamiService service;

    @BeforeEach
    void setUp() throws Exception {
        config = mock(ConfigManager.class);
        when(config.isEnabled()).thenReturn(true);
        when(config.getApiEndpoint()).thenReturn("https://umami.example.com/api/send");
        when(config.getWebsiteId()).thenReturn("site");
        when(config.getPageTitle()).thenReturn("Minecraft Server");
        when(config.getRetryAttempts()).thenReturn(1);
        when(config.getRetryDelay()).thenReturn(100);
        when(config.getQueueCapacity()).thenReturn(50);
        // Safe defaults, as ConfigManager returns them when keys are absent.
        when(config.isAnonymizePlayersEnabled()).thenReturn(true);
        when(config.isForwardIpEnabled()).thenReturn(false);
        when(config.isIncludePlayerNamesEnabled()).thenReturn(false);

        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(ID);
        when(player.getName()).thenReturn("Notch");
        when(player.getAddress()).thenReturn(new InetSocketAddress(InetAddress.getByName("203.0.113.7"), 25565));

        service = new UmamiService(config, new PlayerIdentity(new byte[32]), Logger.getLogger("test"),
                (json, ip) -> {
                    sent.add(new String[] {json, ip});
                    return 200;
                });
    }

    @AfterEach
    void tearDown() {
        service.shutdown(1000);
    }

    @Test
    void defaultsSendPseudonymNoNameNoIp() throws Exception {
        Map<String, Object> data = service.playerData(player);
        assertEquals(new PlayerIdentity(new byte[32]).anonymousId(ID), data.get("player_id"));
        assertFalse(data.containsKey("player_name"));
        assertNull(service.clientIp(player));

        service.sendPlayerEvent("minecraft_player_login", player, Map.of("op", false));
        assertTrue(waitFor(1));
        String json = sent.get(0)[0];
        assertFalse(json.contains("Notch"));
        assertFalse(json.contains(ID.toString()));
        assertFalse(json.contains("203.0.113.7"));
        assertNull(sent.get(0)[1]);
    }

    @Test
    void explicitOptInsSendIpAndName() {
        when(config.isForwardIpEnabled()).thenReturn(true);
        when(config.isIncludePlayerNamesEnabled()).thenReturn(true);
        when(config.isAnonymizePlayersEnabled()).thenReturn(false);
        assertEquals("203.0.113.7", service.clientIp(player));
        Map<String, Object> data = service.playerData(player);
        assertEquals("Notch", data.get("player_name"));
        assertEquals(ID.toString(), data.get("player_id"));
    }

    @Test
    void disablingStopsAllSends() throws Exception {
        when(config.isEnabled()).thenReturn(false);
        assertFalse(service.isActive());
        service.sendEvent("minecraft_plugin_reload", null);
        service.sendPlayerEvent("minecraft_player_chat", player, null);
        assertFalse(service.sendTestEvent().get(1, TimeUnit.SECONDS));
        Thread.sleep(100);
        assertTrue(sent.isEmpty());
    }

    @Test
    void shutdownStopsSends() throws Exception {
        service.shutdown(1000);
        service.sendEvent("x", null);
        Thread.sleep(100);
        assertTrue(sent.isEmpty());
    }

    @Test
    void unconfiguredServiceSendsNothing() {
        when(config.getWebsiteId()).thenReturn("your-website-id");
        assertFalse(service.isConfigured());
        assertFalse(service.isActive());
    }

    private boolean waitFor(int count) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (sent.size() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        return sent.size() >= count;
    }
}
