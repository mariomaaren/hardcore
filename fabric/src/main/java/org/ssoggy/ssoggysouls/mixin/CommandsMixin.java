package org.ssoggy.ssoggysouls.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.ssoggy.ssoggysouls.listener.LimboServerListener;

@Mixin(Commands.class)
public abstract class CommandsMixin {
    // performCommand is the common sink for player chat commands and performPrefixedCommand.
    // In Minecraft 26.4 it is static and receives the execution source plus ParseBox.Result.
    @Inject(
            method = "performCommand(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/commands/ParseBox$Result;Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void onPerformCommand(CommandSourceStack source, ParseBox.Result parseResults, String command, CallbackInfo ci) {
        if (source.getEntity() instanceof ServerPlayer player && LimboServerListener.shouldBlockCommand(player, command)) {
            player.sendSystemMessage(org.ssoggy.ssoggysouls.util.MessageUtil.get("limbo-cannot-leave"));
            ci.cancel();
        }
    }
}
