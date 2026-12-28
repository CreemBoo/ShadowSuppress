package za.shadowswap;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public class ShadowSwapMod implements ModInitializer {
    @Override
    public void onInitialize() {
        ShadowLinks.load();
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) -> ShadowSwapCommand.register(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(ShadowLinks::tick);
    }
}
