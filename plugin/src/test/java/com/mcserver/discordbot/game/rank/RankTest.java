package com.mcserver.discordbot.game.rank;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankTest {

    private static final String SAMPLE = """
            ranks:
              member:
                weight: 0
                default: true
              vip:
                weight: 10
                display: "VIP"
                homes: 6
                warmup: 1
                rtp-cost: 2.5
                cooldowns:
                  rtp: 2m
                  home: no
              mvp:
                weight: 20
                homes: unlimited
                warmup: none
                cooldowns:
                  tpa: 30s
                  back: 1h
            """;

    private static void bad(Runnable r) {
        assertThrows(IllegalArgumentException.class, r::run);
    }

    private static RankSet load(String yaml, List<String> warnings) {
        Map<String, Object> root = new Yaml().load(yaml);
        return RankSet.parse(root.get("ranks"), warnings::add);
    }

    private static Set<String> held(String... nodes) {
        return Set.of(nodes);
    }

    // --- RankSpec

    @Test
    void rankNames() {
        RankSpec.checkId("vip");
        RankSpec.checkId("Gold_2-x");
        RankSpec.checkId("a".repeat(24));
        bad(() -> RankSpec.checkId(""));
        bad(() -> RankSpec.checkId("a".repeat(25)));
        bad(() -> RankSpec.checkId("my rank"));
        bad(() -> RankSpec.checkId("vip.plus"));
        bad(() -> RankSpec.checkId(null));
    }

    @Test
    void weights() {
        assertEquals(0, RankSpec.weight(null));
        assertEquals(10, RankSpec.weight(10));
        assertEquals(RankSpec.MAX_WEIGHT, RankSpec.weight(RankSpec.MAX_WEIGHT));
        bad(() -> RankSpec.weight(-1));
        bad(() -> RankSpec.weight(RankSpec.MAX_WEIGHT + 1));
        bad(() -> RankSpec.weight(1.5));
        bad(() -> RankSpec.weight("high"));
        bad(() -> RankSpec.weight(Double.NaN));
    }

    @Test
    void homeLimits() {
        assertEquals(0, RankSpec.homes(0));
        assertEquals(6, RankSpec.homes(6));
        assertEquals(Rank.UNLIMITED, RankSpec.homes("unlimited"));
        assertEquals(Rank.UNLIMITED, RankSpec.homes(" Unlimited "));
        bad(() -> RankSpec.homes(-1));
        bad(() -> RankSpec.homes(RankSpec.MAX_HOMES + 1));
        bad(() -> RankSpec.homes(2.5));
        bad(() -> RankSpec.homes("many"));
        bad(() -> RankSpec.homes(null));
        bad(() -> RankSpec.homes(Boolean.TRUE));
    }

    @Test
    void seconds() {
        assertEquals(0, RankSpec.seconds(0, "x"));
        assertEquals(45, RankSpec.seconds(45, "x"));
        assertEquals(120, RankSpec.seconds("2m", "x"));
        assertEquals(30, RankSpec.seconds("30s", "x"));
        assertEquals(3_600, RankSpec.seconds("1h", "x"));
        assertEquals(30, RankSpec.seconds("30", "x"));
        assertEquals(0, RankSpec.seconds("none", "x"));
        // YAML 1.1 reads an unquoted "no" or "off" as false: that means none.
        assertEquals(0, RankSpec.seconds(Boolean.FALSE, "x"));
        assertEquals(RankSpec.MAX_SECONDS, RankSpec.seconds(RankSpec.MAX_SECONDS, "x"));
        bad(() -> RankSpec.seconds(Boolean.TRUE, "x"));
        bad(() -> RankSpec.seconds(-1, "x"));
        bad(() -> RankSpec.seconds(RankSpec.MAX_SECONDS + 1, "x"));
        bad(() -> RankSpec.seconds(1.5, "x"));
        bad(() -> RankSpec.seconds("soon", "x"));
        bad(() -> RankSpec.seconds("", "x"));
        bad(() -> RankSpec.seconds(null, "x"));
        bad(() -> RankSpec.seconds(Double.NaN, "x"));
        bad(() -> RankSpec.seconds("1d12h", "x"));
    }

    @Test
    void costs() {
        assertEquals(0, RankSpec.cost(0));
        assertEquals(250, RankSpec.cost(2.5));
        assertEquals(1999, RankSpec.cost(19.99));
        bad(() -> RankSpec.cost(-1));
        bad(() -> RankSpec.cost(Double.NaN));
        bad(() -> RankSpec.cost(Double.POSITIVE_INFINITY));
        bad(() -> RankSpec.cost(RankSpec.MAX_COST * 10));
        bad(() -> RankSpec.cost("free"));
        bad(() -> RankSpec.cost(null));
    }

    @Test
    void displayAndFlag() {
        assertEquals("vip", RankSpec.display(null, "vip"));
        assertEquals("VIP", RankSpec.display(" VIP ", "vip"));
        bad(() -> RankSpec.display("", "vip"));
        bad(() -> RankSpec.display("x".repeat(RankSpec.MAX_DISPLAY + 1), "vip"));
        assertFalse(RankSpec.flag(null, "default"));
        assertTrue(RankSpec.flag(Boolean.TRUE, "default"));
        bad(() -> RankSpec.flag("yes", "default"));
    }

    @Test
    void parseOneRank() {
        Rank rank = RankSpec.parse("vip", Map.of("weight", 10, "homes", 6, "warmup", "5s", "rtp-cost", 1,
                "cooldowns", Map.of("rtp", "5m")));
        assertEquals("vip", rank.id());
        assertEquals(10, rank.weight());
        assertEquals("vip", rank.display());
        assertEquals(6, rank.limit(Rank.HOMES).getAsLong());
        assertEquals(5, rank.limit(Rank.WARMUP).getAsLong());
        assertEquals(100, rank.limit(Rank.RTP_COST).getAsLong());
        assertEquals(300, rank.limit(Rank.cooldownKey("rtp")).getAsLong());
        assertTrue(rank.limit(Rank.cooldownKey("home")).isEmpty());
        assertEquals("minecord.rank.vip", rank.permission());
        assertEquals("minecord.rank.gold", RankSpec.parse("Gold", Map.of()).permission());
    }

    @Test
    void unknownKeysAndKindsAreErrorsNotIgnored() {
        bad(() -> RankSpec.parse("vip", Map.of("home", 5)));              // typo of "homes"
        bad(() -> RankSpec.parse("vip", Map.of("cooldowns", Map.of("fly", "5s"))));
        bad(() -> RankSpec.parse("vip", Map.of("cooldowns", "5s")));
        bad(() -> RankSpec.parse("vip", Map.of("homes", "lots")));
        bad(() -> RankSpec.parse("bad name", Map.of()));
        // An empty "homes:" in YAML is null: refused, not read as 0.
        Map<String, Object> empty = new java.util.HashMap<>();
        empty.put("homes", null);
        bad(() -> RankSpec.parse("vip", empty));
    }

    @Test
    void limitOrFallsBackToConfig() {
        Rank rank = RankSpec.parse("vip", Map.of("homes", 6));
        assertEquals(6, rank.limitOr(Rank.HOMES, 3));
        assertEquals(3, rank.limitOr(Rank.WARMUP, 3));
        // A rank that sets 0 really sets 0 (instant teleport), it does not fall back.
        Rank instant = RankSpec.parse("fast", Map.of("warmup", 0));
        assertEquals(0, instant.limitOr(Rank.WARMUP, 3));
    }

    // --- RankSet

    @Test
    void sampleFileLoadsCleanly() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load(SAMPLE, warnings);
        assertEquals(List.of(), warnings);
        assertEquals(List.of("mvp", "vip", "member"), set.ranks().stream().map(Rank::id).toList());
        Rank vip = set.find("VIP").orElseThrow();
        assertEquals("VIP", vip.display());
        assertEquals(250, vip.limit(Rank.RTP_COST).getAsLong());
        assertEquals(0, vip.limit(Rank.cooldownKey("home")).getAsLong());
        Rank mvp = set.find("mvp").orElseThrow();
        assertEquals(Rank.UNLIMITED, mvp.limit(Rank.HOMES).getAsLong());
        assertEquals(0, mvp.limit(Rank.WARMUP).getAsLong());
        assertEquals(3_600, mvp.limit(Rank.cooldownKey("back")).getAsLong());
        assertTrue(set.find("nope").isEmpty());
        assertTrue(set.find(null).isEmpty());
    }

    @Test
    void highestWeightHeldWins() {
        RankSet set = load(SAMPLE, new ArrayList<>());
        assertEquals("vip", set.resolve(held("minecord.rank.vip")::contains).orElseThrow().id());
        assertEquals("mvp", set.resolve(held("minecord.rank.vip", "minecord.rank.mvp")::contains).orElseThrow().id());
        assertEquals("mvp", set.resolve(held("minecord.rank.mvp", "minecord.rank.vip")::contains).orElseThrow().id());
        assertEquals("mvp", set.resolve(n -> true).orElseThrow().id()); // an op holding every node
    }

    @Test
    void noRankPermissionGivesTheDefaultRank() {
        RankSet set = load(SAMPLE, new ArrayList<>());
        assertEquals("member", set.resolve(n -> false).orElseThrow().id());
        assertEquals("member", set.resolve(held("minecord.homes.5", "minecord.rank")::contains).orElseThrow().id());
        assertEquals("member", set.defaultRank().orElseThrow().id());
    }

    @Test
    void noDefaultRankMeansNoOverrides() {
        RankSet set = load("""
                ranks:
                  vip:
                    weight: 10
                    homes: 6
                """, new ArrayList<>());
        assertTrue(set.resolve(n -> false).isEmpty());
        assertTrue(set.defaultRank().isEmpty());
        assertEquals("vip", set.resolve(held("minecord.rank.vip")::contains).orElseThrow().id());
    }

    @Test
    void rankPermissionIsCaseInsensitiveOnTheRankName() {
        RankSet set = load("""
                ranks:
                  Gold:
                    weight: 5
                """, new ArrayList<>());
        assertEquals("Gold", set.resolve(held("minecord.rank.gold")::contains).orElseThrow().id());
    }

    @Test
    void emptyAndMissingSections() {
        List<String> warnings = new ArrayList<>();
        assertTrue(RankSet.parse(null, warnings::add).isEmpty());
        assertTrue(RankSet.parse(Map.of(), warnings::add).isEmpty());
        assertEquals(List.of(), warnings);
        assertTrue(RankSet.EMPTY.resolve(n -> true).isEmpty());
        // "ranks: [a, b]" instead of a map
        assertTrue(RankSet.parse(List.of("a"), warnings::add).isEmpty());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("No ranks loaded"));
    }

    @Test
    void oneBadRankIsSkippedAndTheRestLoad() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load("""
                ranks:
                  vip:
                    weight: 10
                    homes: lots
                  mvp:
                    weight: 20
                    homes: 9
                  broken: 5
                  typo:
                    weight: 30
                    home: 4
                """, warnings);
        assertEquals(List.of("mvp"), set.ranks().stream().map(Rank::id).toList());
        assertEquals(3, warnings.size());
        assertTrue(warnings.get(0).contains("'vip'") && warnings.get(0).contains("homes"));
        assertTrue(warnings.get(1).contains("'broken'"));
        assertTrue(warnings.get(2).contains("'typo'") && warnings.get(2).contains("unknown key 'home'"));
    }

    @Test
    void duplicatesAreRefusedNotMerged() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load("""
                ranks:
                  vip:
                    weight: 10
                    homes: 6
                  VIP:
                    weight: 11
                    homes: 99
                  gold:
                    weight: 10
                  a:
                    weight: 1
                    default: true
                  b:
                    weight: 2
                    default: true
                """, warnings);
        assertEquals(List.of("vip", "a"), set.ranks().stream().map(Rank::id).toList());
        assertEquals(3, warnings.size());
        assertEquals(6, set.find("vip").orElseThrow().limit(Rank.HOMES).getAsLong());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("'VIP'") && w.contains("already used by 'vip'")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("'gold'") && w.contains("weight 10")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("'b'") && w.contains("already the default rank")));
        assertEquals("a", set.defaultRank().orElseThrow().id());
        assertTrue(set.find("gold").isEmpty());
    }

    @Test
    void integerAndSymbolNamesFromYaml() {
        // YAML turns "5:" into an Integer key; it is a valid rank name once converted.
        List<String> warnings = new ArrayList<>();
        RankSet set = load("""
                ranks:
                  5:
                    weight: 3
                """, warnings);
        assertEquals(List.of(), warnings);
        assertEquals("5", set.ranks().get(0).id());
    }
}
