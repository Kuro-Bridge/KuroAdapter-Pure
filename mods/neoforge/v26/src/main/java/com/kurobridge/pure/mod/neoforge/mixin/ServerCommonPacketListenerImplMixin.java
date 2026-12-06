// NeoForge 档位 2 断线 Mixin：拦截 ServerCommonPacketListenerImpl#disconnect 区分 kick 与 ban
package com.kurobridge.pure.mod.neoforge.mixin;

import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.neoforge.KuroBridgeNeoForgeMod;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截 {@link ServerCommonPacketListenerImpl#disconnect(DisconnectionDetails)}：仅在当前监听器为
 * {@link ServerGamePacketListenerImpl} 时识别游戏内玩家踢出/封禁并上报 {@link ModBridge}。
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerImplMixin {

    @Shadow
    @Final
    protected MinecraftServer server;

    @Inject(method = "disconnect(Lnet/minecraft/network/DisconnectionDetails;)V", at = @At("HEAD"), require = 0)
    private void kurobridge$onDisconnect(DisconnectionDetails details, CallbackInfo ci) {
        if (!((Object) this instanceof ServerGamePacketListenerImpl gameListener)) {
            return;
        }
        ModBridge bridge = KuroBridgeNeoForgeMod.activeBridge();
        if (bridge == null) {
            return;
        }
        ServerPlayer player = gameListener.getPlayer();
        if (player == null) {
            return;
        }
        String rawReason = details == null || details.reason() == null
                ? ""
                : details.reason().getString();
        boolean banned = isPlayerBanned(server, player);
        bridge.onPlayerKickOrBan(player.getScoreboardName(), player.getUUID(), rawReason, banned);
    }

    private static boolean isPlayerBanned(MinecraftServer server, ServerPlayer player) {
        if (server == null) {
            return false;
        }
        try {
            return server.getPlayerList().getBans().isBanned(player.nameAndId());
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
