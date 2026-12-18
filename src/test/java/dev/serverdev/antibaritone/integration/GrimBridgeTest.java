package dev.serverdev.antibaritone.integration;

import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.external.ExternalCheckApi;
import ac.grim.grimac.api.external.ExternalCheckDefinition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimBridgeTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @AfterEach
    void clearApi() {
        GrimAPIProvider.api = null;
    }

    @Test
    void activatesAndRegistersTheCheck() throws ReflectiveOperationException {
        FakeApi api = new FakeApi();
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();

        assertTrue(bridge.activate(GrimCheck.INSTANCE));
        assertTrue(bridge.isActive());
        assertEquals(1, api.definitions.size());
        assertEquals(1, bridge.registered().size());
        assertEquals("antibaritone", api.definitions.get(0).id());
        assertEquals("AntiBaritone", api.definitions.get(0).name());
        assertEquals("AntiBaritone", api.definitions.get(0).configName());
    }

    @Test
    void unsupportedApiIsNotAnActivation() throws ReflectiveOperationException {
        GrimAPIProvider.api = new Object();
        GrimBridge bridge = bridge();

        assertFalse(bridge.activate(GrimCheck.INSTANCE));
        assertFalse(bridge.isActive());
    }

    @Test
    void nullProviderIsNotAnActivation() {
        GrimAPIProvider.api = null;
        GrimBridge bridge = bridge();

        assertThrows(IllegalStateException.class, () -> bridge.activate(GrimCheck.INSTANCE));
        assertFalse(bridge.isActive());
    }

    @Test
    void flagUsesTheRegisteredIdAndTruncatesVerbose() throws ReflectiveOperationException {
        FakeApi api = new FakeApi();
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();
        assertTrue(bridge.activate(GrimCheck.INSTANCE));

        String verbose = "x".repeat(GrimBridge.MAX_VERBOSE + 20);
        assertTrue(bridge.flag(PLAYER, "antibaritone", verbose));
        assertEquals(List.of("antibaritone"), api.flagIds);
        assertEquals(GrimBridge.MAX_VERBOSE, api.flagPayloads.get(0).length());
    }

    @Test
    void flagForUnknownOrUnregisteredCheckIsRejected() throws ReflectiveOperationException {
        FakeApi api = new FakeApi();
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();
        assertTrue(bridge.activate(GrimCheck.INSTANCE));

        assertFalse(bridge.flag(PLAYER, "antibaritone.unknown", "x"));
        assertTrue(api.flagIds.isEmpty());
    }

    @Test
    void failedFlagIsContained() throws ReflectiveOperationException {
        FakeApi api = new FakeApi();
        api.failFlags = true;
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();
        assertTrue(bridge.activate(GrimCheck.INSTANCE));

        assertFalse(bridge.flag(PLAYER, "antibaritone", "x"));
    }

    @Test
    void deactivateUnregistersTheCheck() throws ReflectiveOperationException {
        FakeApi api = new FakeApi();
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();
        assertTrue(bridge.activate(GrimCheck.INSTANCE));

        bridge.deactivate();

        assertFalse(bridge.isActive());
        assertEquals(List.of("antibaritone"), api.unregistered);
        assertTrue(api.definitions.isEmpty());
    }

    @Test
    void failedRegistrationIsRolledBack() {
        FakeApi api = new FakeApi();
        api.failOnRegister = 0;
        GrimAPIProvider.api = api;
        GrimBridge bridge = bridge();

        assertThrows(ReflectiveOperationException.class, () -> bridge.activate(GrimCheck.INSTANCE));

        assertFalse(bridge.isActive());
        assertTrue(api.definitions.isEmpty());
        assertEquals(List.of("antibaritone"), api.unregistered);
    }

    private static GrimBridge bridge() {
        return new GrimBridge(GrimBridgeTest.class.getClassLoader(), Logger.getLogger("GrimBridgeTest"));
    }

    private static final class FakeApi implements ExternalCheckApi {
        private final List<ExternalCheckDefinition> definitions = new ArrayList<>();
        private final List<String> unregistered = new ArrayList<>();
        private final List<String> flagIds = new ArrayList<>();
        private final List<String> flagPayloads = new ArrayList<>();
        private int failOnRegister = -1;
        private boolean failFlags;

        @Override
        public void register(ExternalCheckDefinition definition) {
            if (definitions.size() == failOnRegister) {
                throw new IllegalStateException("registration rejected");
            }
            definitions.add(definition);
        }

        @Override
        public boolean unregister(String checkId) {
            unregistered.add(checkId);
            definitions.removeIf(definition -> definition.id().equals(checkId));
            return true;
        }

        @Override
        public boolean flag(UUID playerId, String checkId, String verbose) {
            if (failFlags) {
                throw new IllegalStateException("flag rejected");
            }
            flagIds.add(checkId);
            flagPayloads.add(verbose);
            return true;
        }

        @Override
        public Collection<ExternalCheckDefinition> getRegisteredChecks() {
            return List.copyOf(definitions);
        }
    }
}