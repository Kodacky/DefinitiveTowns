package com.definitivetowns.jmaddon;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.payload.MinecraftRegisterPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

/**
 * Client-only mod. Receives claim snapshots from the Definitive Towns server plugin on the plugin-message
 * channel {@code definitivetowns:claims} (protocol: docs/JOURNEYMAP.md) and hands them to
 * {@link ClaimOverlays}, which draws them through the JourneyMap API ({@link ClaimsJourneyMapPlugin}).
 */
@Mod(value = DtJourneyMapAddon.MOD_ID, dist = Dist.CLIENT)
public final class DtJourneyMapAddon {
    public static final String MOD_ID = "definitivetowns_jm";
    public static final Logger LOG = LoggerFactory.getLogger("DefinitiveTowns-JourneyMap");
    public static final ResourceLocation CHANNEL = ResourceLocation.fromNamespaceAndPath("definitivetowns", "claims");

    /** The server sends raw UTF-8 JSON as the whole payload body (Bukkit plugin message). */
    public record ClaimsPayload(byte[] data) implements CustomPacketPayload {
        public static final Type<ClaimsPayload> TYPE = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, ClaimsPayload> CODEC = StreamCodec.of(
                (buf, payload) -> buf.writeBytes(payload.data()),
                buf -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new ClaimsPayload(bytes);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public DtJourneyMapAddon(IEventBus modBus) {
        modBus.addListener(DtJourneyMapAddon::registerPayloads);
        NeoForge.EVENT_BUS.addListener(DtJourneyMapAddon::onLogin);
        NeoForge.EVENT_BUS.addListener(DtJourneyMapAddon::onLogout);
        NeoForge.EVENT_BUS.addListener(DtJourneyMapAddon::onTick);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // optional: servers without Definitive Towns (or vanilla servers) never block the connection
        event.registrar("1").optional().playToClient(ClaimsPayload.TYPE, ClaimsPayload.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClaimOverlays.accept(payload.data())));
    }

    /**
     * Tells the Bukkit side that this client listens on the channel ({@code minecraft:register}), so the
     * plugin starts sending (config journeymap.only-to-listening-clients).
     */
    private static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        try {
            event.getPlayer().connection.send(new ServerboundCustomPayloadPacket(new MinecraftRegisterPayload(Set.of(CHANNEL))));
        } catch (RuntimeException e) {
            LOG.warn("Could not announce the {} channel: {}", CHANNEL, e.toString());
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClaimOverlays.clear();
    }

    /** Clears the overlays when the player changes dimension; the server sends the new world's claims. */
    private static void onTick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        ClaimOverlays.checkDimension(level == null ? null : level.dimension());
    }
}
