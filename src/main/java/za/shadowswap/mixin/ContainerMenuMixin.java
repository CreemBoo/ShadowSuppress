package za.shadowswap.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import za.shadowswap.ShadowLinks;

/**
 * Automatic, no command needed, no chat message.
 *
 * Whenever a player places a whole stack from their cursor into an EMPTY slot of a
 * block container (barrel, chest, shulker box...) while their offhand is empty,
 * the placement is done the "Java swap" way:
 *   1. the item goes to the offhand
 *   2. the item is written into the container (comparators update -> suppressor)
 *   3. the item is removed from the offhand
 * Normally that's identical to a normal placement. If update suppression interrupts
 * step 2, step 3 never happens: the same item is in the offhand AND the container.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class ContainerMenuMixin {
    private static final int OFFHAND_SLOT = 40;

    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void shadowswap$onClick(int slotId, int button, ContainerInput clickType, Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer sp) || clickType != ContainerInput.PICKUP || button != 0) return;

        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        if (slotId < 0 || slotId >= menu.slots.size()) return;
        Slot slot = menu.slots.get(slotId);
        if (!(slot.container instanceof BlockEntity)) return; // only barrels, chests, shulkers, etc.

        ItemStack carried = menu.getCarried();
        if (carried.isEmpty() || slot.hasItem() || !slot.mayPlace(carried)) return;
        if (carried.getCount() > slot.getMaxStackSize(carried)) return;

        Inventory inv = sp.getInventory();
        if (!inv.getItem(OFFHAND_SLOT).isEmpty()) return; // offhand busy: act normally

        ci.cancel();

        menu.setCarried(ItemStack.EMPTY);
        inv.setItem(OFFHAND_SLOT, carried);

        boolean suppressed = false;
        try {
            slot.container.setItem(slot.getContainerSlot(), carried);
            slot.container.setChanged();
        } catch (Throwable t) {
            suppressed = true;
        }

        if (suppressed) {
            if (slot.container instanceof BlockEntity be) {
                ShadowLinks.register(sp, be, slot.getContainerSlot(), carried);
            }
        } else {
            inv.setItem(OFFHAND_SLOT, ItemStack.EMPTY);
        }
        menu.broadcastFullState();
    }

    // Before any comparator reads a container, re-join a moved shadow item so the
    // comparator doesn't see a fake "empty" slot while you move the totem around.
    @Inject(method = "getRedstoneSignalFromContainer", at = @At("HEAD"))
    private static void shadowswap$beforeComparatorRead(Container container, CallbackInfoReturnable<Integer> cir) {
        if (container != null) ShadowLinks.relinkNow(container);
    }
}
