package world.hv2.umami;

import java.io.IOException;
import java.security.SecureRandom;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;
import world.hv2.umami.commands.UmamiCommand;
import world.hv2.umami.config.ConfigManager;
import world.hv2.umami.listeners.PlayerEventListener;
import world.hv2.umami.services.EndpointPolicy;
import world.hv2.umami.services.PlayerIdentity;
import world.hv2.umami.services.UmamiService;

/**
 * Main plugin class for the Umami Analytics plugin.
 *
 * <p>The command is always registered so {@code /umami reload} can turn analytics on or off.
 * Listeners and the network client only exist while analytics are enabled, configured and the
 * endpoint passes {@link EndpointPolicy}.
 */
public class UmamiPlugin extends JavaPlugin {

    static final String SALT_FILE = "privacy-salt.key";
    private static final long SHUTDOWN_FLUSH_MS = 2000L;

    private ConfigManager configManager;
    private UmamiService umamiService;
    private PlayerEventListener playerEventListener;
    private boolean legacySslWarned;

    @Override
    public void onEnable() {
        configManager = new ConfigManager(this);
        configManager.loadConfig();

        PluginCommand command = getCommand("umami");
        if (command != null) {
            UmamiCommand umamiCommand = new UmamiCommand(this, configManager);
            command.setExecutor(umamiCommand);
            command.setTabCompleter(umamiCommand);
        }

        if (startAnalytics()) {
            umamiService.sendEvent("minecraft_server_startup", null);
        }
    }

    @Override
    public void onDisable() {
        if (umamiService != null) {
            umamiService.sendEvent("minecraft_server_shutdown", null);
        }
        stopAnalytics(SHUTDOWN_FLUSH_MS);
        getLogger().info("Umami Analytics plugin has been disabled!");
    }

    /** Re-reads config.yml and rebuilds listeners and the sender from scratch. */
    public void reloadAnalytics() {
        stopAnalytics(0L);
        configManager.reloadConfig();
        if (startAnalytics()) {
            umamiService.sendEvent("minecraft_plugin_reload", null);
        }
    }

    private boolean startAnalytics() {
        if (configManager.isLegacyIgnoreSslSet() && !legacySslWarned) {
            legacySslWarned = true;
            getLogger().warning("umami.api.ignore_ssl_certificates was removed and is ignored; "
                    + "certificates are always verified. Remove the key from config.yml.");
        }
        if (!configManager.isEnabled()) {
            getLogger().info("Umami analytics is disabled; no tracking listeners or network clients were started.");
            return false;
        }
        String endpoint = configManager.getApiEndpoint();
        if (endpoint.equals("https://your-umami-instance.com/api/send")
                || configManager.getWebsiteId().equals("your-website-id")) {
            getLogger().warning("Umami analytics is enabled but not configured; nothing will be sent.");
            return false;
        }
        switch (EndpointPolicy.check(endpoint)) {
            case REJECTED:
                getLogger().warning("Umami endpoint must use https:// (plain http:// is only allowed for "
                        + "localhost or private-LAN IPs); analytics stay off.");
                return false;
            case ALLOWED_PLAINTEXT_LAN:
                getLogger().warning("Umami endpoint uses plain http:// on a local network; "
                        + "the API key is sent unencrypted.");
                break;
            default:
                break;
        }

        PlayerIdentity identity;
        try {
            identity = new PlayerIdentity(PlayerIdentity.loadOrCreateSalt(
                    getDataFolder().toPath().resolve(SALT_FILE), new SecureRandom()));
        } catch (IOException | IllegalArgumentException e) {
            getLogger().warning("Could not read or create " + SALT_FILE + " (" + e.getMessage()
                    + "); analytics stay off.");
            return false;
        }

        umamiService = new UmamiService(configManager, identity, getLogger());
        playerEventListener = new PlayerEventListener(configManager, umamiService);
        getServer().getPluginManager().registerEvents(playerEventListener, this);
        getLogger().info("Umami Analytics tracking has been enabled!");
        return true;
    }

    private void stopAnalytics(long flushMillis) {
        if (playerEventListener != null) {
            HandlerList.unregisterAll(playerEventListener);
            playerEventListener.clear();
            playerEventListener = null;
        }
        if (umamiService != null) {
            umamiService.shutdown(flushMillis);
            umamiService = null;
        }
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    /** @return the running service, or null while analytics are off. */
    public UmamiService getUmamiService() {
        return umamiService;
    }
}
