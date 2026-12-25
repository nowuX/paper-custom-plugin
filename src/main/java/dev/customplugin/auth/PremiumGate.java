package dev.customplugin.auth;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.papermc.paper.network.ChannelInitializeListenerHolder;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.function.BiPredicate;
import net.kyori.adventure.key.Key;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundChatSessionUpdatePacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import net.minecraft.util.StringUtil;
import org.slf4j.Logger;

/**
 * Runs the vanilla Mojang login for chosen names while the server stays in offline mode.
 *
 * <p>This is the only class that touches server internals. If an update breaks it, the gate turns itself off
 * and premium players fall back to their password.
 */
final class PremiumGate {

    private static final Key LISTENER = Key.key("customplugin", "premium_gate");
    private static final String HANDLER = "customplugin_premium_gate";
    private static final String PACKET_HANDLER = "packet_handler";

    private final BiPredicate<String, InetAddress> required;
    private final Logger logger;
    private volatile boolean active;
    private Field challenge;

    /** The predicate decides, on a network thread, whether a name must pass the Mojang login. */
    PremiumGate(BiPredicate<String, InetAddress> required, Logger logger) {
        this.required = required;
        this.logger = logger;
    }

    void install() {
        try {
            challenge = ServerLoginPacketListenerImpl.class.getDeclaredField("challenge");
            challenge.setAccessible(true);
            ChannelInitializeListenerHolder.addListener(LISTENER,
                channel -> channel.pipeline().addBefore(PACKET_HANDLER, HANDLER, new Handler()));
            active = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            fail(e);
        }
    }

    void uninstall() {
        if (active) {
            active = false;
            ChannelInitializeListenerHolder.removeListener(LISTENER);
        }
    }

    boolean isActive() {
        return active;
    }

    private void fail(Throwable cause) {
        active = false;
        logger.error("Premium login does not work on this Paper build. Premium players need their password.", cause);
    }

    /** Sends the encryption request that an online-mode server would send. Vanilla handles the reply. */
    private void requestMojangLogin(Connection connection, ServerLoginPacketListenerImpl login,
                                    ServerboundHelloPacket hello) throws ReflectiveOperationException {
        byte[] token = (byte[]) challenge.get(login);
        byte[] publicKey = MinecraftServer.getServer().getKeyPair().getPublic().getEncoded();
        login.requestedUuid = hello.profileId();
        login.requestedUsername = hello.name();
        login.state = ServerLoginPacketListenerImpl.State.KEY;
        connection.send(new ClientboundHelloPacket("", publicKey, token, true));
    }

    private final class Handler extends ChannelInboundHandlerAdapter {

        @Override
        public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
            if (message instanceof ServerboundHelloPacket hello) {
                onHello(context, hello);
            } else if (!(message instanceof ServerboundChatSessionUpdatePacket)) {
                super.channelRead(context, message);
            }
            // Dropped otherwise: the chat key is signed for the Mojang id, but the player keeps the offline id
            // that owns their data, and the server kicks on a mismatch. Chat works unsigned, as for everyone else.
        }

        private void onHello(ChannelHandlerContext context, ServerboundHelloPacket hello) {
            ChannelPipeline pipeline = context.pipeline();
            List<String> names = pipeline.names();
            if (names.indexOf(PACKET_HANDLER) != names.indexOf(HANDLER) + 1) {
                // Floodgate sits in between and must see Bedrock logins first.
                pipeline.remove(this);
                pipeline.addBefore(PACKET_HANDLER, HANDLER, new Handler());
                context.fireChannelRead(hello);
                return;
            }
            Connection connection = (Connection) pipeline.get(PACKET_HANDLER);
            if (active && StringUtil.isReasonablePlayerName(hello.name())
                && connection.getPacketListener() instanceof ServerLoginPacketListenerImpl login
                && login.state == ServerLoginPacketListenerImpl.State.HELLO
                && connection.getRemoteAddress() instanceof InetSocketAddress address
                && required.test(hello.name(), address.getAddress())) {
                try {
                    requestMojangLogin(connection, login, hello);
                    return;
                } catch (ReflectiveOperationException | LinkageError e) {
                    fail(e);
                }
            }
            pipeline.remove(this);
            context.fireChannelRead(hello);
        }
    }
}
