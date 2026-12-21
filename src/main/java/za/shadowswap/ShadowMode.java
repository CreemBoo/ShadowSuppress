package za.shadowswap;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Players who ran /shadowswap arm and haven't placed an item yet. */
public final class ShadowMode {
    private static final Set<UUID> ARMED = ConcurrentHashMap.newKeySet();
    private ShadowMode() {}
    public static void arm(UUID id) { ARMED.add(id); }
    public static boolean consume(UUID id) { return ARMED.remove(id); }
    public static boolean isArmed(UUID id) { return ARMED.contains(id); }
}
