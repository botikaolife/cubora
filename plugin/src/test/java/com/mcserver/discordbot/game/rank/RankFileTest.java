package com.mcserver.discordbot.game.rank;

import com.mcserver.discordbot.game.home.HomeStore;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 6B2: ranks.yml text to {@link RankSet}, and the rules that turn a rank into the limit that applies. */
class RankFileTest {

    private static final String FILE = """
            ranks:
              member:
                weight: 0
                default: true
                homes: 2
              vip:
                weight: 10
                homes: 6
                warmup: 1
                rtp-cost: 0
                cooldowns:
                  rtp: 2m
                  home: none
              mvp:
                weight: 20
                homes: unlimited
                warmup: none
                rtp-cost: 2.5
            """;

    private static RankSet load(String text, List<String> warnings) {
        return RankFile.parse(text, warnings::add);
    }

    private static Optional<Rank> rank(RankSet set, String... held) {
        Set<String> nodes = Set.of(held);
        return set.resolve(nodes::contains);
    }

    // ---- the file

    @Test
    void readsARealFile() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load(FILE, warnings);
        assertEquals(List.of(), warnings);
        assertEquals(List.of("mvp", "vip", "member"), set.ranks().stream().map(Rank::id).toList());
        assertEquals("member", set.defaultRank().orElseThrow().id());
    }

    @Test
    void emptyAndCommentOnlyFilesChangeNothing() {
        List<String> warnings = new ArrayList<>();
        assertTrue(load("", warnings).isEmpty());
        assertTrue(load("# nothing here\n", warnings).isEmpty());
        assertTrue(load("ranks:\n", warnings).isEmpty());
        assertTrue(load("ranks: {}\n", warnings).isEmpty());
        assertEquals(List.of(), warnings);
    }

    @Test
    void anUnreadableFileIsAnErrorSoTheCallerKeepsTheOldRanks() {
        assertThrows(IllegalArgumentException.class, () -> load("ranks:\n  vip:\n   weight: [1\n", new ArrayList<>()));
        assertThrows(IllegalArgumentException.class, () -> load("- a\n- b\n", new ArrayList<>()));
        assertThrows(IllegalArgumentException.class, () -> load("just text", new ArrayList<>()));
    }

    @Test
    void aRepeatedKeyMakesTheFileUnreadableInsteadOfSilentlyTakingTheLastOne() {
        String twiceHomes = "ranks:\n  vip:\n    weight: 1\n    homes: 5\n    homes: 9\n";
        assertThrows(IllegalArgumentException.class, () -> load(twiceHomes, new ArrayList<>()));
        String twiceRank = "ranks:\n  vip:\n    weight: 1\n  vip:\n    weight: 2\n";
        assertThrows(IllegalArgumentException.class, () -> load(twiceRank, new ArrayList<>()));
    }

    @Test
    void aTypoedTopLevelKeyIsReported() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load("rank:\n  vip:\n    weight: 1\n", warnings);
        assertTrue(set.isEmpty());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("'rank'"), warnings.get(0));
    }

    @Test
    void oneBadRankIsSkippedAndTheOthersLoad() {
        List<String> warnings = new ArrayList<>();
        RankSet set = load("""
                ranks:
                  good:
                    weight: 1
                  bad:
                    weight: 2
                    home: 3
                """, warnings);
        assertEquals(List.of("good"), set.ranks().stream().map(Rank::id).toList());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("'bad'") && warnings.get(0).contains("'home'"), warnings.get(0));
    }

    // ---- the shipped file

    private static String shipped() throws Exception {
        try (InputStream in = RankFileTest.class.getResourceAsStream("/ranks.yml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void shippedFileChangesNothingUntilEdited() throws Exception {
        List<String> warnings = new ArrayList<>();
        assertTrue(load(shipped(), warnings).isEmpty());
        assertEquals(List.of(), warnings);
    }

    /** The commented examples are what an admin will uncomment; they must be valid as written. */
    @Test
    void shippedExamplesAreValidWhenUncommented() throws Exception {
        StringBuilder out = new StringBuilder();
        boolean inExamples = false; // the header comment also has "#   " lines; only the block after "ranks: {}" counts
        for (String line : shipped().split("\\R")) {
            if (line.equals("ranks: {}")) {
                inExamples = true;
                out.append("ranks:\n");
            } else if (inExamples && line.startsWith("#   ")) {
                out.append(line.substring(2)).append('\n'); // "#   member:" -> "  member:"
            }
        }
        List<String> warnings = new ArrayList<>();
        RankSet set = load(out.toString(), warnings);
        assertEquals(List.of(), warnings);
        assertEquals(List.of("mvp", "vip", "member"), set.ranks().stream().map(Rank::id).toList());
        assertEquals(-1L, set.find("mvp").orElseThrow().limit(Rank.HOMES).getAsLong());
        assertEquals(120L, set.find("vip").orElseThrow().limit("cooldown.rtp").getAsLong());
        assertTrue(set.defaultRank().isPresent());
    }

    // ---- limits

    @Test
    void noRankMeansConfigValues() {
        Optional<Rank> none = Optional.empty();
        assertEquals(3, RankLimits.homes(none, 3));
        assertEquals(3, RankLimits.warmup(none, 3));
        assertEquals(300, RankLimits.cooldown(none, "rtp", 300));
        assertEquals(250, RankLimits.rtpCostCents(none, 2.5));
        assertEquals(0, RankLimits.rtpCostCents(none, 0));
    }

    @Test
    void aRankOverridesOnlyWhatItLists() {
        RankSet set = load(FILE, new ArrayList<>());
        Optional<Rank> vip = rank(set, "minecord.rank.vip");
        assertEquals(6, RankLimits.homes(vip, 3));
        assertEquals(1, RankLimits.warmup(vip, 3));
        assertEquals(120, RankLimits.cooldown(vip, "rtp", 300));
        assertEquals(0, RankLimits.cooldown(vip, "home", 5), "'none' is a real 0");
        assertEquals(10, RankLimits.cooldown(vip, "tpa", 10), "not listed: config value");
        assertEquals(5, RankLimits.cooldown(vip, "warp", 5));
    }

    @Test
    void aListedZeroIsNotUnset() {
        RankSet set = load(FILE, new ArrayList<>());
        Optional<Rank> vip = rank(set, "minecord.rank.vip");
        assertEquals(0, RankLimits.rtpCostCents(vip, 50), "rtp-cost: 0 makes it free even when config charges");
        Optional<Rank> mvp = rank(set, "minecord.rank.mvp");
        assertEquals(0, RankLimits.warmup(mvp, 3));
        assertEquals(250, RankLimits.rtpCostCents(mvp, 0), "a rank can also charge more than config");
    }

    @Test
    void highestWeightWinsAndDefaultCatchesTheRest() {
        RankSet set = load(FILE, new ArrayList<>());
        assertEquals("mvp", rank(set, "minecord.rank.vip", "minecord.rank.mvp").orElseThrow().id());
        assertEquals("vip", rank(set, "minecord.rank.vip").orElseThrow().id());
        assertEquals("member", rank(set).orElseThrow().id());
        assertEquals(2, RankLimits.homes(rank(set), 3), "the default rank also overrides");
    }

    @Test
    void unlimitedHomesSurvivePermissionExtras() {
        RankSet set = load(FILE, new ArrayList<>());
        int base = RankLimits.homes(rank(set, "minecord.rank.mvp"), 3);
        assertEquals(-1, base);
        assertEquals(-1, HomeStore.resolveLimit(base, false, List.of("minecord.homes.5")));
    }

    @Test
    void homePermissionsStillCountWhenHigherThanTheRank() {
        RankSet set = load(FILE, new ArrayList<>());
        int base = RankLimits.homes(rank(set, "minecord.rank.vip"), 3);
        assertEquals(6, HomeStore.resolveLimit(base, false, List.of("minecord.homes.4")));
        assertEquals(9, HomeStore.resolveLimit(base, false, List.of("minecord.homes.9")));
        assertEquals(-1, HomeStore.resolveLimit(base, true, List.of()));
    }

    @Test
    void aRankCanLowerTheLimitBelowConfig() {
        RankSet set = load("ranks:\n  guest:\n    weight: 1\n    default: true\n    homes: 0\n", new ArrayList<>());
        assertEquals(0, RankLimits.homes(rank(set), 3));
    }

    @Test
    void costIsCentsAndBadConfigCostsAreFree() {
        assertEquals(1050, RankLimits.centsOf(10.5));
        assertEquals(0, RankLimits.centsOf(-3));
        assertEquals(0, RankLimits.centsOf(Double.NaN));
    }

    @Test
    void anOpWithNoRankNodeSetIsNotRanked() {
        // Bukkit answers hasPermission = true for an undeclared node when the player is an op; isPermissionSet is false.
        RankSet set = load(FILE, new ArrayList<>());
        var op = RankLimits.holder(node -> false, node -> true);
        assertEquals("member", set.resolve(op).orElseThrow().id());
        var vip = RankLimits.holder(node -> node.equals("minecord.rank.vip"), node -> true);
        assertEquals("vip", set.resolve(vip).orElseThrow().id());
        var denied = RankLimits.holder(node -> true, node -> false); // set to false by the permissions plugin
        assertEquals("member", set.resolve(denied).orElseThrow().id());
        assertFalse(RankLimits.holder(node -> true, node -> false).test("minecord.rank.vip"));
    }
}
