package dev.giqnt.leafpvp.sumo;

import dev.giqnt.leafpvp.duel.api.MinigameContext;
import dev.giqnt.leafpvp.duel.api.RoundStat;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
final class SumoStats {
    static final List<RoundStat> DECLARED = List.of(
            new RoundStat("placement", "순위", value -> Math.round(value) + "위"),
            RoundStat.count("hits", "때린 횟수"),
            RoundStat.count("knockoffs", "떨어뜨린 횟수"),
            RoundStat.time("survival_time", "생존 시간"));

    private static final int KNOCKOFF_WINDOW_TICKS = 100;
    private static final int MIN_TEAMS_FOR_PLACEMENT = 3;
    private static final int MIN_PLAYERS_FOR_SURVIVAL_TIME = 3;

    private record Hit(UUID attacker, int tick) {}

    private static final class Entry {
        private final int team;
        private int hits;
        private int knockoffs;
        private @Nullable Hit lastHitTaken;
        private @Nullable Integer eliminatedAt;

        private Entry(final int team) {
            this.team = team;
        }
    }

    private final Map<UUID, Entry> entries = new HashMap<>();
    private @Nullable Integer fightStartedAt;

    void start(final Collection<UUID> players, final List<List<UUID>> teams) {
        for (int team = 0; team < teams.size(); team++) {
            for (final UUID uuid : teams.get(team)) {
                if (players.contains(uuid)) entries.put(uuid, new Entry(team));
            }
        }
    }

    void startFight() {
        fightStartedAt = Bukkit.getCurrentTick();
    }

    void hit(final UUID attacker, final UUID victim) {
        final Entry dealer = entries.get(attacker);
        final Entry taker = entries.get(victim);
        if (dealer == null || taker == null) return;
        dealer.hits++;
        taker.lastHitTaken = new Hit(attacker, Bukkit.getCurrentTick());
    }

    void fall(final UUID uuid) {
        final Entry entry = entries.get(uuid);
        if (entry == null || entry.lastHitTaken == null) return;
        if (Bukkit.getCurrentTick() - entry.lastHitTaken.tick() > KNOCKOFF_WINDOW_TICKS) return;
        entries.get(entry.lastHitTaken.attacker()).knockoffs++;
    }

    void eliminate(final UUID uuid) {
        final Entry entry = entries.get(uuid);
        if (entry != null) entry.eliminatedAt = Bukkit.getCurrentTick();
    }

    void save(final MinigameContext context) {
        final Map<Integer, Integer> lastTicks = new HashMap<>();
        for (final Entry entry : entries.values()) {
            lastTicks.merge(entry.team, entry.eliminatedAt == null ? Integer.MAX_VALUE : entry.eliminatedAt, Math::max);
        }
        entries.forEach((uuid, entry) -> {
            if (lastTicks.size() >= MIN_TEAMS_FOR_PLACEMENT) {
                final int teamLastTick = lastTicks.get(entry.team);
                final long outlasting = lastTicks.values().stream()
                        .filter(lastTick -> lastTick > teamLastTick)
                        .count();
                context.setStat(uuid, "placement", outlasting + 1);
            }
            context.setStat(uuid, "hits", entry.hits);
            context.setStat(uuid, "knockoffs", entry.knockoffs);
            if (entries.size() >= MIN_PLAYERS_FOR_SURVIVAL_TIME) {
                context.setStat(uuid, "survival_time", survivalTicks(entry));
            }
        });
    }

    private int survivalTicks(final Entry entry) {
        if (fightStartedAt == null) return 0;
        final int end = entry.eliminatedAt == null ? Bukkit.getCurrentTick() : entry.eliminatedAt;
        return Math.max(0, end - fightStartedAt);
    }
}
