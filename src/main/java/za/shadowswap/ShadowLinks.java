package za.shadowswap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Keeps shadow links alive across relogs and restarts.
 *
 * When a shadow is made, the item gets an invisible tag and the link
 * (player, container position, slot) is saved to config/shadowswap_links.json.
 * Every second, for online players, the mod finds the tagged item in the
 * player's inventory and puts that exact same item object back into the
 * container slot, re-joining the two.
 *
 * You can move the linked item around your inventory: if the link breaks while you still have it, the mod
 * re-joins it instead of firing. Only when the barrel copy is gone AND you no
 * longer have the item (it popped) does it update the comparators and forget the link.
 */
public final class ShadowLinks {
    private static final String KEY = "shadowswap_id";
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("shadowswap_links.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Link {
        String id;
        String player;
        String dimension;
        long pos;
        int slot;
    }

    private static List<Link> links = new ArrayList<>();
    private static int tickCounter = 0;

    private ShadowLinks() {}

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE)) {
                    List<Link> loaded = GSON.fromJson(r, new TypeToken<List<Link>>() {}.getType());
                    if (loaded != null) links = loaded;
                }
            }
        } catch (Exception e) {
            links = new ArrayList<>();
        }
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) {
                GSON.toJson(links, w);
            }
        } catch (Exception ignored) {
        }
    }

    /** Call right after a successful shadow. stack = the shared item object. */
    public static void register(ServerPlayer player, BlockEntity be, int containerSlot, ItemStack stack) {
        if (be.getLevel() == null) return;
        String id = UUID.randomUUID().toString();
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(KEY, id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag)); // tags both sides: same object

        Link link = new Link();
        link.id = id;
        link.player = player.getUUID().toString();
        link.dimension = be.getLevel().dimension().toString();
        link.pos = be.getBlockPos().asLong();
        link.slot = containerSlot;
        links.add(link);
        save();
    }

    private static String idOf(ItemStack stack) {
        if (stack.isEmpty()) return "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return "";
        return data.copyTag().getStringOr(KEY, "");
    }

    public static void tick(MinecraftServer server) {
        if (++tickCounter < 20 || links.isEmpty()) return;
        tickCounter = 0;

        boolean changed = false;
        for (Link link : new ArrayList<>(links)) {
            ServerLevel level = null;
            for (ServerLevel l : server.getAllLevels()) {
                if (l.dimension().toString().equals(link.dimension)) { level = l; break; }
            }
            if (level == null) continue;
            BlockPos pos = BlockPos.of(link.pos);
            if (!level.isLoaded(pos)) continue; // chunk not loaded: try later

            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof Container container) || link.slot >= container.getContainerSize()) {
                links.remove(link); changed = true; continue; // container gone
            }

            ServerPlayer player = server.getPlayerList().getPlayer(UUID.fromString(link.player));
            if (player == null) continue; // offline: decide when they're back

            ItemStack inBox = container.getItem(link.slot);
            if (!inBox.isEmpty() && !link.id.equals(idOf(inBox))) {
                links.remove(link); changed = true; continue; // someone swapped the item out
            }

            // Find the tagged item on the player: inventory, or held on the cursor mid-move.
            ItemStack mine = ItemStack.EMPTY;
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (link.id.equals(idOf(inv.getItem(i)))) { mine = inv.getItem(i); break; }
            }
            if (mine.isEmpty() && link.id.equals(idOf(player.containerMenu.getCarried()))) {
                mine = player.containerMenu.getCarried();
            }

            if (!mine.isEmpty()) {
                // Player still has it (maybe moved it to another slot): re-join, don't fire.
                if (mine != inBox) {
                    try { container.setItem(link.slot, mine); } catch (Throwable ignored) {}
                }
                continue;
            }

            if (inBox.isEmpty()) {
                // Player no longer has it and the barrel copy is gone: it popped.
                // Wake up the comparators so the stasis fires, then forget the link.
                try { container.setChanged(); } catch (Throwable ignored) {}
                links.remove(link); changed = true;
            }
        }
        if (changed) save();
    }
}
