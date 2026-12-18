package dev.serverdev.antibaritone.packet;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import dev.serverdev.antibaritone.record.Recorder;
import dev.serverdev.antibaritone.session.ActionKind;
import dev.serverdev.antibaritone.session.Session;
import dev.serverdev.antibaritone.session.SessionRegistry;

import java.util.function.IntSupplier;

/**
 * Netty-side capture. This listener never performs analysis: it copies primitive values into the
 * per-player rings and updates a few flags. All decisions are made on the server main thread.
 */
public final class CaptureListener extends PacketListenerAbstract {

    private final SessionRegistry registry;
    private final Recorder recorder;
    private final IntSupplier tickSupplier;

    public CaptureListener(SessionRegistry registry, Recorder recorder, IntSupplier tickSupplier) {
        super(PacketListenerPriority.MONITOR);
        this.registry = registry;
        this.recorder = recorder;
        this.tickSupplier = tickSupplier;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getUser() == null) {
            return;
        }
        Session session = registry.get(event.getUser().getUUID());
        if (session == null) {
            return;
        }
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            handleFlying(event, session);
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            handleDigging(event, session);
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            handlePlacement(event, session);
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            handleEntityAction(event, session);
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_INPUT) {
            handleInput(event, session);
        }
    }

    private void handleInput(PacketReceiveEvent event, Session session) {
        com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerInput packet =
                new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerInput(event);
        int flags = dev.serverdev.antibaritone.session.InputFlags.of(packet.isForward(), packet.isBackward(),
                packet.isLeft(), packet.isRight(), packet.isJump(), packet.isShift(), packet.isSprint());
        long nano = System.nanoTime();
        int tick = tickSupplier.getAsInt();
        session.onInput(flags, tick);
        recorder.input(session, flags, nano, tick);
    }

    private void handleFlying(PacketReceiveEvent event, Session session) {
        WrapperPlayClientPlayerFlying packet = new WrapperPlayClientPlayerFlying(event);
        Location location = packet.getLocation();
        long nano = System.nanoTime();
        int tick = tickSupplier.getAsInt();
        if (packet.hasPositionChanged()) {
            session.onPosition(location.getX(), location.getY(), location.getZ(), nano, tick, packet.isOnGround());
            recorder.position(session, location.getX(), location.getY(), location.getZ(), nano, tick,
                    packet.isOnGround());
        }
        if (packet.hasRotationChanged()) {
            session.onRotation(location.getYaw(), location.getPitch(), nano, tick);
            recorder.rotation(session, location.getYaw(), location.getPitch(), nano, tick);
        }
    }

    private void handleDigging(PacketReceiveEvent event, Session session) {
        WrapperPlayClientPlayerDigging packet = new WrapperPlayClientPlayerDigging(event);
        ActionKind kind;
        DiggingAction action = packet.getAction();
        if (action == DiggingAction.START_DIGGING) {
            kind = ActionKind.DIG_START;
        } else if (action == DiggingAction.FINISHED_DIGGING) {
            kind = ActionKind.DIG_FINISH;
        } else if (action == DiggingAction.CANCELLED_DIGGING) {
            kind = ActionKind.DIG_ABORT;
        } else {
            return;
        }
        Vector3i position = packet.getBlockPosition();
        BlockFace face = packet.getBlockFace();
        int faceValue = face == null ? -1 : face.getFaceValue();
        long nano = System.nanoTime();
        int tick = tickSupplier.getAsInt();
        session.onAction(kind, position.x, position.y, position.z, faceValue, 0.0F, 0.0F, 0.0F, nano, tick);
        recorder.action(session, kind, position.x, position.y, position.z, faceValue, 0.0F, 0.0F, 0.0F,
                nano, tick, session.sprinting(), session.sneaking());
    }

    private void handlePlacement(PacketReceiveEvent event, Session session) {
        WrapperPlayClientPlayerBlockPlacement packet = new WrapperPlayClientPlayerBlockPlacement(event);
        Vector3i position = packet.getBlockPosition();
        BlockFace face = packet.getFace();
        Vector3f cursor = packet.getCursorPosition();
        int faceValue = face == null ? -1 : face.getFaceValue();
        long nano = System.nanoTime();
        int tick = tickSupplier.getAsInt();
        session.onAction(ActionKind.PLACE, position.x, position.y, position.z, faceValue,
                cursor.x, cursor.y, cursor.z, nano, tick);
        recorder.action(session, ActionKind.PLACE, position.x, position.y, position.z, faceValue,
                cursor.x, cursor.y, cursor.z, nano, tick, session.sprinting(), session.sneaking());
    }

    private void handleEntityAction(PacketReceiveEvent event, Session session) {
        WrapperPlayClientEntityAction packet = new WrapperPlayClientEntityAction(event);
        WrapperPlayClientEntityAction.Action action = packet.getAction();
        if (action == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
            session.setSprinting(true);
        } else if (action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
            session.setSprinting(false);
        } else if (action == WrapperPlayClientEntityAction.Action.START_SNEAKING) {
            session.setSneaking(true);
        } else if (action == WrapperPlayClientEntityAction.Action.STOP_SNEAKING) {
            session.setSneaking(false);
        } else if (action == WrapperPlayClientEntityAction.Action.START_FLYING_WITH_ELYTRA) {
            session.setGliding(true);
        }
    }
}