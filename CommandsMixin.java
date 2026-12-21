package za.shadowswap.mixin;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import za.shadowswap.ShadowSwapCommand;

// Registers /shadowswap without needing Fabric API.
@Mixin(Commands.class)
public abstract class CommandsMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void shadowswap$register(Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {
        ShadowSwapCommand.register(((Commands) (Object) this).getDispatcher());
    }
}
