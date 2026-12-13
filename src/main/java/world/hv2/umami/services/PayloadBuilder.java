package world.hv2.umami.services;

import com.google.gson.JsonObject;
import java.util.Map;

/** Builds the Umami /api/send JSON body from already-snapshotted primitive data. */
public final class PayloadBuilder {

    private PayloadBuilder() {
    }

    public static String build(String websiteId, String title, String eventName, Map<String, Object> eventData) {
        JsonObject payload = new JsonObject();
        payload.addProperty("language", "en-US");
        payload.addProperty("title", title == null || title.isBlank() ? "Minecraft Server" : title);
        String url = "/game";
        if (eventData != null && eventData.get("world") != null) {
            url = "/" + eventData.get("world");
        }
        payload.addProperty("url", url);
        payload.addProperty("website", websiteId);
        payload.addProperty("name", eventName);

        if (eventData != null && !eventData.isEmpty()) {
            JsonObject data = new JsonObject();
            for (Map.Entry<String, Object> entry : eventData.entrySet()) {
                Object value = entry.getValue();
                if (value == null) {
                    continue;
                }
                if (value instanceof Number number) {
                    data.addProperty(entry.getKey(), number);
                } else if (value instanceof Boolean bool) {
                    data.addProperty(entry.getKey(), bool);
                } else {
                    data.addProperty(entry.getKey(), value.toString());
                }
            }
            payload.add("data", data);
        }

        JsonObject root = new JsonObject();
        root.addProperty("type", "event");
        root.add("payload", payload);
        return root.toString();
    }
}
