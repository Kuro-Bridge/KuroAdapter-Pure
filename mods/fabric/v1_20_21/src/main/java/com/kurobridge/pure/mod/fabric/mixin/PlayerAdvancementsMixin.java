// Fabric 档位 1 进度达成 Mixin：拦截 PlayerAdvancements#award 在完成状态跃迁时上报 advancement 事件
package com.kurobridge.pure.mod.fabric.mixin;

import com.kurobridge.pure.mod.common.ModBridge;
import com.kurobridge.pure.mod.fabric.KuroBridgeFabricMod;
import java.util.Optional;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 监听 {@link PlayerAdvancements#award(AdvancementHolder, String)} 完成跃迁：仅当进度拥有 {@link DisplayInfo}
 * 且 {@code shouldAnnounceChat()} 为 {@code true} 时交由 {@link ModBridge#onPlayerAdvancement} 过滤与发送。
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {

    @Shadow
    private ServerPlayer player;

    @Inject(
            method = "award(Lnet/minecraft/advancements/AdvancementHolder;Ljava/lang/String;)Z",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/advancements/Advancement;display()Ljava/util/Optional;"),
            require = 0)
    private void kurobridge$onAdvancementAward(
            AdvancementHolder advancement, String criterionKey, CallbackInfoReturnable<Boolean> cir) {
        ModBridge bridge = KuroBridgeFabricMod.activeBridge();
        if (bridge == null || player == null || advancement == null) {
            return;
        }
        Optional<DisplayInfo> displayOpt = advancement.value().display();
        if (displayOpt.isEmpty()) {
            return;
        }
        DisplayInfo display = displayOpt.get();
        if (!display.shouldAnnounceChat()) {
            return;
        }
        String title = display.getTitle() == null ? "" : display.getTitle().getString();
        String frameType = display.getType() == null ? null : display.getType().getSerializedName();
        bridge.onPlayerAdvancement(player.getScoreboardName(), advancement.id().toString(), title, frameType);
    }
}
