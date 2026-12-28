package za.shadowswap;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * /shadowswap <1-9|offhand>
 *
 * Look at a barrel/chest and run it. Like Java's number-key swap, it writes the
 * container FIRST (which updates comparators and can set off your suppressor),
 * then writes your inventory slot. If suppression interrupts it between those
 * two writes, the same item ends up in both places: item shadowing.
 * If nothing interrupts it, it's just a normal swap.
 */
public final class ShadowSwapCommand {
    private static final int OFFHAND_SLOT = 40;

    private ShadowSwapCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("shadowswap")
                .then(Commands.literal("arm").executes(ShadowSwapCommand::arm))
                .then(Commands.argument("slot", StringArgumentType.word())
                        .executes(ShadowSwapCommand::run)));
    }

    private static int arm(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ShadowMode.arm(player.getUUID());
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[ShadowSwap] Armed. Open the barrel, pick up your totem, and tap an EMPTY barrel slot."), false);
        return 1;
    }

    private static int run(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String arg = StringArgumentType.getString(ctx, "slot").toLowerCase();

        int invSlot;
        if (arg.equals("offhand")) {
            invSlot = OFFHAND_SLOT;
        } else {
            try {
                int n = Integer.parseInt(arg);
                if (n < 1 || n > 9) throw new NumberFormatException();
                invSlot = n - 1;
            } catch (NumberFormatException e) {
                source.sendFailure(Component.literal("Use a hotbar number 1-9, or 'offhand'."));
                return 0;
            }
        }

        HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
        if (hit.getType() != HitResult.Type.BLOCK) {
            source.sendFailure(Component.literal("Look at a barrel or chest first."));
            return 0;
        }
        BlockPos pos = ((BlockHitResult) hit).getBlockPos();
        ServerLevel level = source.getLevel();
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            source.sendFailure(Component.literal("That block has no inventory."));
            return 0;
        }

        Inventory inv = player.getInventory();
        ItemStack held = inv.getItem(invSlot);
        if (held.isEmpty()) {
            source.sendFailure(Component.literal("That slot is empty."));
            return 0;
        }

        int target = -1;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (container.getItem(i).isEmpty() && container.canPlaceItem(i, held)) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            source.sendFailure(Component.literal("No empty slot in that container."));
            return 0;
        }

        // Write 1: the container. setChanged() updates comparators -> suppressor.
        try {
            container.setItem(target, held);
            container.setChanged();
        } catch (Throwable t) {
            ShadowLinks.register(player, be, target, held);
            source.sendSuccess(() -> Component.literal(
                    "Suppressed! The item is now in the container AND your slot."), false);
            return 1;
        }

        // Write 2: your inventory. Only reached if suppression didn't fire.
        inv.setItem(invSlot, ItemStack.EMPTY);
        source.sendSuccess(() -> Component.literal(
                "Swap finished normally - suppression did NOT fire, so the item was just moved."), false);
        return 1;
    }
}
