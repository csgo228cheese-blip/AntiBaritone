package dev.serverdev.antibaritone.integration;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Detects Bedrock (Geyser / Floodgate) players without a hard dependency.
 *
 * <p>Bedrock clients do not produce Java mouse-quantised rotations, so every angular detector would be
 * unreliable for them. Both APIs are resolved reflectively; when neither plugin is installed the
 * detector simply returns false.</p>
 */
public final class BedrockDetector {

    private final Method floodgateIsBedrock;
    private final Object floodgateApi;
    private final Method geyserConnectionByUuid;
    private final Object geyserApi;

    public BedrockDetector() {
        Method floodgateMethod = null;
        Object floodgateInstance = null;
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = apiClass.getMethod("getInstance");
            floodgateInstance = getInstance.invoke(null);
            floodgateMethod = apiClass.getMethod("isFloodgatePlayer", UUID.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            floodgateInstance = null;
            floodgateMethod = null;
        }
        this.floodgateApi = floodgateInstance;
        this.floodgateIsBedrock = floodgateMethod;

        Method geyserMethod = null;
        Object geyserInstance = null;
        try {
            Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Method api = apiClass.getMethod("api");
            geyserInstance = api.invoke(null);
            geyserMethod = apiClass.getMethod("connectionByUuid", UUID.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            geyserInstance = null;
            geyserMethod = null;
        }
        this.geyserApi = geyserInstance;
        this.geyserConnectionByUuid = geyserMethod;
    }

    public boolean isBedrock(UUID uuid) {
        if (floodgateApi != null && floodgateIsBedrock != null) {
            try {
                Object result = floodgateIsBedrock.invoke(floodgateApi, uuid);
                if (result instanceof Boolean value && value) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
                // Fall through to the Geyser check.
            }
        }
        if (geyserApi != null && geyserConnectionByUuid != null) {
            try {
                Object result = geyserConnectionByUuid.invoke(geyserApi, uuid);
                if (result instanceof Optional<?> optional) {
                    return optional.isPresent();
                }
            } catch (ReflectiveOperationException ignored) {
                // Neither API answered: treat the player as Java.
            }
        }
        return false;
    }

    public boolean available() {
        return floodgateApi != null || geyserApi != null;
    }
}