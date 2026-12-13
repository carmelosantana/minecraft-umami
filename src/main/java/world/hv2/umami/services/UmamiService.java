package world.hv2.umami.services;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.bukkit.entity.Player;
import world.hv2.umami.config.ConfigManager;

/**
 * Sends analytics to Umami.
 *
 * <p>Callers snapshot everything on their own thread (the main thread for most events): this
 * class reads player data synchronously in {@link #sendPlayerEvent}, builds the JSON there, and
 * only hands a string to the single bounded sender thread. Nothing on the sender thread touches
 * the Bukkit API.
 */
public class UmamiService {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final ConfigManager configManager;
    private final PlayerIdentity identity;
    private final Logger logger;
    private final OkHttpClient httpClient;
    private final DeliveryClient deliveryClient;
    private final EventDispatcher dispatcher;
    private final String websiteId;
    private final String pageTitle;
    private volatile boolean active = true;

    public UmamiService(ConfigManager configManager, PlayerIdentity identity, Logger logger) {
        this(configManager, identity, logger, null);
    }

    /** Test seam: a non-null transport replaces the HTTP client. */
    UmamiService(ConfigManager configManager, PlayerIdentity identity, Logger logger,
                 DeliveryClient.Transport transportOverride) {
        this.configManager = configManager;
        this.identity = identity;
        this.logger = logger;
        this.websiteId = configManager.getWebsiteId();
        this.pageTitle = configManager.getPageTitle();

        DeliveryClient.Transport transport;
        if (transportOverride != null) {
            this.httpClient = null;
            transport = transportOverride;
        } else {
            int timeout = configManager.getTimeout();
            // No custom trust manager: the platform's certificate and hostname checks always apply.
            // Redirects are refused so a 30x can't bounce the bearer key to another host or to HTTP.
            this.httpClient = new OkHttpClient.Builder()
                    .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                    .readTimeout(timeout, TimeUnit.MILLISECONDS)
                    .writeTimeout(timeout, TimeUnit.MILLISECONDS)
                    .callTimeout(timeout * 2L, TimeUnit.MILLISECONDS)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .retryOnConnectionFailure(false)
                    .build();
            transport = this::post;
        }
        this.deliveryClient = new DeliveryClient(transport, configManager.getRetryAttempts(),
                configManager.getRetryDelay(), Thread::sleep, System::currentTimeMillis, logger);
        this.dispatcher = new EventDispatcher(configManager.getQueueCapacity());
    }

    private int post(String json, String clientIp) throws IOException {
        Request.Builder builder = new Request.Builder()
                .url(configManager.getApiEndpoint())
                .post(RequestBody.create(json, JSON))
                .header("User-Agent", "")
                .header("Content-Type", "application/json");
        if (clientIp != null && !clientIp.isEmpty()) {
            builder.header("X-Forwarded-For", clientIp);
        }
        String apiKey = configManager.getApiKey();
        if (apiKey != null && !apiKey.isEmpty()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        if (configManager.isLogApiCallsEnabled()) {
            logger.info("POST to Umami endpoint");
        }
        try (Response response = httpClient.newCall(builder.build()).execute()) {
            return response.code();
        }
    }

    /** Every send passes this gate: service running, plugin enabled, configured, not halted. */
    public boolean isActive() {
        return active && configManager.isEnabled() && isConfigured() && !deliveryClient.isHalted();
    }

    public void sendEvent(String eventName, Map<String, Object> eventData) {
        enqueue(eventName, eventData, null);
    }

    /**
     * Snapshots the player's identity on the calling thread and queues the event.
     * By default the id is an HMAC pseudonym, no name is sent and no IP is forwarded.
     */
    public void sendPlayerEvent(String eventName, Player player, Map<String, Object> additionalData) {
        if (!isActive() || deliveryClient.isPaused()) {
            return;
        }
        Map<String, Object> eventData = playerData(player);
        if (additionalData != null) {
            eventData.putAll(additionalData);
        }
        enqueue(eventName, eventData, clientIp(player));
    }

    Map<String, Object> playerData(Player player) {
        Map<String, Object> data = new HashMap<>();
        if (configManager.isAnonymizePlayersEnabled()) {
            data.put("player_id", identity.anonymousId(player.getUniqueId()));
        } else {
            data.put("player_id", player.getUniqueId().toString());
        }
        if (configManager.isIncludePlayerNamesEnabled()) {
            data.put("player_name", player.getName());
        }
        return data;
    }

    String clientIp(Player player) {
        if (!configManager.isForwardIpEnabled()) {
            return null;
        }
        InetSocketAddress address = player.getAddress();
        if (address == null || address.getAddress() == null) {
            return null;
        }
        return address.getAddress().getHostAddress();
    }

    private void enqueue(String eventName, Map<String, Object> eventData, String clientIp) {
        if (!isActive() || deliveryClient.isPaused()) {
            return;
        }
        String json = PayloadBuilder.build(websiteId, pageTitle, eventName, eventData);
        if (configManager.isLogEventsEnabled()) {
            logger.info("Queueing event: " + eventName);
        }
        if (!dispatcher.submit(() -> {
            if (active) {
                deliveryClient.deliver(json, clientIp);
            }
        }) && configManager.isDebugEnabled()) {
            logger.fine("Umami queue full; dropped " + eventName);
        }
    }

    /** Sends a test event on the sender thread; completes off the main thread. */
    public CompletableFuture<Boolean> sendTestEvent() {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        if (!isActive()) {
            result.complete(false);
            return result;
        }
        Map<String, Object> testData = new HashMap<>();
        testData.put("test", true);
        testData.put("timestamp", System.currentTimeMillis());
        String json = PayloadBuilder.build(websiteId, pageTitle, "minecraft_plugin_test", testData);
        if (!dispatcher.submit(() -> result.complete(
                active && deliveryClient.deliver(json, null) == DeliveryClient.Outcome.SENT))) {
            result.complete(false);
        }
        return result;
    }

    public boolean isConfigured() {
        return !configManager.getApiEndpoint().equals("https://your-umami-instance.com/api/send")
                && !configManager.getWebsiteId().equals("your-website-id");
    }

    public boolean isHalted() {
        return deliveryClient.isHalted();
    }

    public boolean isPaused() {
        return deliveryClient.isPaused();
    }

    public long getDroppedCount() {
        return dispatcher.droppedCount();
    }

    public int getQueuedCount() {
        return dispatcher.queuedCount();
    }

    public void forgetPlayer(java.util.UUID uuid) {
        identity.forget(uuid);
    }

    /**
     * Stops all sending. Waits up to {@code waitMillis} for queued events (such as the shutdown
     * event) to go out, then interrupts the sender.
     */
    public void shutdown(long waitMillis) {
        dispatcher.shutdown(waitMillis);
        active = false;
        if (httpClient != null) {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
