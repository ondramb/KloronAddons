package cz.kloron.addons.compat;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;

/** Retain positive reward-screen evidence briefly; never classify by an active slayer alone here. */
public final class DungeonDropContext {
    private static final long RECENT_NS = 8_000_000_000L;
    private static final Pattern REWARD = Pattern.compile(
        "^(?:(?:wood|gold|diamond|emerald|obsidian|bedrock) chest(?: rewards)?|dungeon(?: chest)? rewards)(?:\\s*(?:[(:–-].+))?$");
    private static final Pattern STAR = Pattern.compile("^(?:first|second|third|fourth|fifth) master star$");
    private static final Set<String> UNIQUE = Set.of(
        "dark claymore", "giant's sword", "necron's handle", "implosion", "shadow warp", "wither shield",
        "precursor eye", "shadow fury", "fel skull");
    private static long lastReward = Long.MIN_VALUE;
    private static Object lastConnection;

    public static void observe(Minecraft client) {
        Object connection = client.getConnection();
        if (connection != lastConnection) {
            lastConnection = connection;
            lastReward = Long.MIN_VALUE;
        }
        if (connection == null) return;
        var screen = client.gui.screen();
        if (screen != null && isReward(normalize(screen.getTitle().getString()))) lastReward = System.nanoTime();
    }

    public static boolean matches(String name, String area, String screen) {
        long elapsed = lastReward == Long.MIN_VALUE ? Long.MAX_VALUE : System.nanoTime() - lastReward;
        return matchesAt(name, area, screen, elapsed);
    }

    static boolean matchesAt(String name, String area, String screen, long elapsed) {
        String item = normalize(name), sidebar = normalize(area), title = normalize(screen);
        if (item.endsWith(" dye") || sidebar.contains("kuudra") || title.equals("paid chest") ||
                title.equals("free chest") || title.contains("superpairs") || title.contains("chronomatron") ||
                title.contains("ultrasequencer") || title.contains("experiment")) return false;
        if (isReward(title) || sidebar.contains("catacombs") || sidebar.contains("dungeon cleared")
                || sidebar.contains("dungeon score")) return true;
        if (UNIQUE.contains(item) || STAR.matcher(item).matches()) return true;
        // A generic menu (e.g. inventory) may replace Croesus's chest before the chat packet arrives.
        return elapsed >= 0 && elapsed <= RECENT_NS
                && (sidebar.isEmpty() || sidebar.contains("dungeon hub"));
    }

    private static boolean isReward(String text) {
        return REWARD.matcher(text).matches() || text.contains("catacombs - floor")
                || text.contains("catacombs - entrance");
    }

    private static String normalize(String s) {
        return s.replaceAll("(?i)§[0-9a-fk-orx]", "").replace('’', '\'').strip().toLowerCase(Locale.ROOT);
    }
}
