package world.hv2.umami.listeners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import world.hv2.umami.config.ConfigManager;
import world.hv2.umami.services.UmamiService;

class PlayerEventListenerTest {

    private ConfigManager config;
    private UmamiService service;
    private PlayerEventListener listener;
    private Player player;

    @BeforeEach
    void setUp() {
        config = mock(ConfigManager.class);
        service = mock(UmamiService.class);
        when(service.isActive()).thenReturn(true);
        listener = new PlayerEventListener(config, service);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    }

    @Test
    void joinTimeIsRemovedOnQuitEvenWhenLogoutTrackingIsOff() {
        when(config.isPlayerLoginTracked()).thenReturn(true);
        when(config.isPlayerLogoutTracked()).thenReturn(false);
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);

        listener.onPlayerJoin(join);
        assertEquals(1, listener.trackedSessionCount());
        listener.onPlayerQuit(quit);
        assertEquals(0, listener.trackedSessionCount());
        verify(service).forgetPlayer(player.getUniqueId());
    }

    @Test
    void clearDropsSessions() {
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);
        listener.clear();
        assertEquals(0, listener.trackedSessionCount());
    }

    @Test
    void inactiveServiceSendsNothing() {
        when(service.isActive()).thenReturn(false);
        when(config.isPlayerLoginTracked()).thenReturn(true);
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(player);
        listener.onPlayerJoin(join);
        verify(service, never()).sendPlayerEvent(anyString(), any(), any());
    }

    @Test
    void deathEventOmitsNamesByDefault() {
        when(config.isPlayerDeathsTracked()).thenReturn(true);
        Player killer = mock(Player.class);
        when(killer.getName()).thenReturn("Killer");
        when(player.getKiller()).thenReturn(killer);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        when(death.getDeathMessage()).thenReturn("Notch was slain by Killer");

        listener.onPlayerDeath(death);

        verify(service).sendPlayerEvent(eq("minecraft_player_death"), eq(player), argThat(data ->
                !data.containsKey("killer") && !data.containsKey("death_message")
                        && "pvp".equals(data.get("death_type"))));
    }
}
