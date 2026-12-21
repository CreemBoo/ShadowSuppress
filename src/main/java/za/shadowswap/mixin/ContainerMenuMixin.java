package za.shadowswap.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import za.shadowswap.ShadowMode;

/**
 * After /shadowswap arm, the next time you place an item from your cursor into an
 * EMPTY slot of a barrel/chest, it's done the "Java swap" way:
 *   1. the item goes to your offhand
 *   2. the item is written into the container (comparators update -> suppressor)
 *   3. the item is removed from your offhand
 * If suppression interrupts step 2, step 3 never happens and the same item is
 * in your offhand AND the container: shadowed. Otherwise it's a normal move.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class ContainerMenuMixin {
    private static final int OFFHAND_SLOT = 40;

    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void shadowswap$onClick(int slotId, int button, ContainerInput clickType, Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer sp) || clickType != ContainerInput.PICKUP) return;
        if (!ShadowMode.isArmed(sp.getUUID())) return;

        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        if (slotId < 0 || slotId >= menu.slots.size()) return;
        Slot slot = menu.slots.get(slotId);
        if (slot.container instanceof Inventory) return; // only the barrel/chest part

        ItemStack carried = menu.getCarried();
        if (carried.isEmpty() || slot.hasItem() || !slot.mayPlace(carried)) return;

        Inventory inv = sp.getInventory();
        if (!inv.getItem(OFFHAND_SLOT).isEmpty()) {
            sp.sendSystemMessage(Component.literal("[ShadowSwap] Empty your offhand first."));
            return;
        }

        ci.cancel();
        ShadowMode.consume(sp.getUUID());

        menu.setCarried(ItemStack.EMPTY);
        inv.setItem(OFFHAND_SLOT, carried);

        boolean suppressed = false;
        try {
            slot.container.setItem(slot.getContainerSlot(), carried);
            slot.container.setChanged();
        } catch (Throwable t) {
            suppressed = true;
        }

        if (!suppressed) {
            inv.setItem(OFFHAND_SLOT, ItemStack.EMPTY);
            sp.sendSystemMessage(Component.literal(
                    "[ShadowSwap] Suppressor did NOT fire - item was just moved. Check your wiring."));
        } else {
            sp.sendSystemMessage(Component.literal(
                    "[ShadowSwap] Suppressed! Item is now in the container AND your offhand. Close and reopen to check."));
        }
        menu.broadcastFullState();
    }
}
