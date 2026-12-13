package world.hv2.umami.listeners;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import world.hv2.umami.config.ConfigManager;
import world.hv2.umami.services.UmamiService;

/**
 * Turns player events into analytics. Every handler checks the cheap gates first (tracking flag,
 * service active) and snapshots primitive values on the event thread before queueing.
 */
public class PlayerEventListener implements Listener {

    private final UmamiService umamiService;
    private final ConfigManager configManager;
    private final Map<UUID, Long> playerJoinTimes = new ConcurrentHashMap<>();

    public PlayerEventListener(ConfigManager configManager, UmamiService umamiService) {
        this.configManager = configManager;
        this.umamiService = umamiService;
    }

    private boolean tracking(boolean flag) {
        return flag && umamiService.isActive();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        playerJoinTimes.put(player.getUniqueId(), System.currentTimeMillis());

        if (!tracking(configManager.isPlayerLoginTracked()) || shouldIgnorePlayer(player)) {
            return;
        }
        Map<String, Object> eventData = new HashMap<>();
        eventData.put("first_join", !player.hasPlayedBefore());
        eventData.put("op", player.isOp());
        umamiService.sendPlayerEvent("minecraft_player_login", player, eventData);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Long joinTime = playerJoinTimes.remove(uuid);
        try {
            if (!tracking(configManager.isPlayerLogoutTracked()) || shouldIgnorePlayer(player)) {
                return;
            }
            Map<String, Object> eventData = new HashMap<>();
            if (joinTime != null) {
                long sessionTime = (System.currentTimeMillis() - joinTime) / 1000;
                if (sessionTime < configManager.getMinSessionTime()) {
                    return;
                }
                eventData.put("session_time", sessionTime);
            }
            eventData.put("op", player.isOp());
            umamiService.sendPlayerEvent("minecraft_player_logout", player, eventData);
        } finally {
            umamiService.forgetPlayer(uuid);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        if (!tracking(configManager.isPlayerChatTracked())) {
            return;
        }
        Player player = event.getPlayer();
        if (shouldIgnorePlayer(player)) {
            return;
        }
        // Only the length is sent, never the text.
        Map<String, Object> eventData = new HashMap<>();
        eventData.put("message_length", event.getMessage().length());
        eventData.put("recipients", event.getRecipients().size());
        umamiService.sendPlayerEvent("minecraft_player_chat", player, eventData);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraftItem(CraftItemEvent event) {
        if (!tracking(configManager.isCraftingTracked()) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (shouldIgnorePlayer(player)) {
            return;
        }
        Map<String, Object> eventData = new HashMap<>();
        eventData.put("item", event.getRecipe().getResult().getType().name().toLowerCase(Locale.ROOT));
        eventData.put("amount", event.getRecipe().getResult().getAmount());
        umamiService.sendPlayerEvent("minecraft_player_craft", player, eventData);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!tracking(configManager.isPlayerDeathsTracked())) {
            return;
        }
        Player player = event.getEntity();
        if (shouldIgnorePlayer(player)) {
            return;
        }
        boolean includeNames = configManager.isIncludePlayerNamesEnabled();
        Map<String, Object> eventData = new HashMap<>();
        Player killer = player.getKiller();
        eventData.put("death_type", killer != null ? "pvp" : "environment");
        if (includeNames) {
            // Death messages and killer names identify players; only sent when explicitly enabled.
            if (event.getDeathMessage() != null) {
                eventData.put("death_message", event.getDeathMessage());
            }
            if (killer != null) {
                eventData.put("killer", killer.getName());
            }
        }
        eventData.put("keep_inventory", event.getKeepInventory());
        eventData.put("exp_dropped", event.getDroppedExp());
        umamiService.sendPlayerEvent("minecraft_player_death", player, eventData);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!tracking(configManager.isItemPickupTracked()) || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (shouldIgnorePlayer(player)) {
            return;
        }
        Map<String, Object> eventData = new HashMap<>();
        eventData.put("item", event.getItem().getItemStack().getType().name().toLowerCase(Locale.ROOT));
        eventData.put("amount", event.getItem().getItemStack().getAmount());
        umamiService.sendPlayerEvent("minecraft_player_pickup", player, eventData);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        if (!tracking(configManager.isPlayerKillsTracked())) {
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer == null || shouldIgnorePlayer(killer)) {
            return;
        }
        Map<String, Object> eventData = new HashMap<>();
        eventData.put("victim_type", event.getEntity().getType().name().toLowerCase(Locale.ROOT));
        eventData.put("exp_dropped", event.getDroppedExp());
        if (event.getEntity() instanceof Player victim) {
            eventData.put("kill_type", "pvp");
            if (configManager.isIncludePlayerNamesEnabled()) {
                eventData.put("victim_name", victim.getName());
            }
        } else {
            eventData.put("kill_type", "mob");
        }
        umamiService.sendPlayerEvent("minecraft_player_kill", killer, eventData);
    }

    /** Forget all session state; called when the listener is unregistered. */
    public void clear() {
        playerJoinTimes.clear();
    }

    int trackedSessionCount() {
        return playerJoinTimes.size();
    }

    private boolean shouldIgnorePlayer(Player player) {
        if (configManager.isIgnoreOpsEnabled() && player.isOp()) {
            return true;
        }
        return configManager.isIgnoreCreativeEnabled() && player.getGameMode() == GameMode.CREATIVE;
    }
}
