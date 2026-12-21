package com.mcserver.discordbot.game.rank;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankViewTest {

    private static final RankSet RANKS = RankFile.parse("""
            ranks:
              member:
                weight: 0
                default: true
                display: "Member"
              vip:
                weight: 10
                display: "VIP"
                homes: 6
                warmup: 1
                rtp-cost: 0
                cooldowns:
                  rtp: 2m
                  home: none
              mvp:
                weight: 20
                display: "MVP"
                homes: unlimited
                warmup: none
              plain:
                weight: 5
            """, w -> { throw new AssertionError("unexpected warning: " + w); });

    private static final RankView.Baseline BASE = new RankView.Baseline(3,
            Map.of("home", 5, "warp", 5, "spawn", 5, "tpa", 10, "back", 10, "rtp", 300), 2.5, "$");

    private static Optional<Rank> rank(String id) {
        return RANKS.find(id);
    }

    @Test
    void aRankListsOnlyWhatItChanges() {
        assertEquals("homes 6; warm-up 1s; /rtp cost free; cooldowns home none, rtp 2m",
                RankView.overrides(rank("vip").get(), "$"));
        assertEquals("homes unlimited; warm-up instant", RankView.overrides(rank("mvp").get(), "$"));
        assertEquals("no limit changes", RankView.overrides(rank("plain").get(), "$"));
    }

    @Test
    void cooldownsFollowTheOrderOfTheTeleportKindsNotTheFile() {
        // vip writes rtp before home; Rank.COOLDOWN_KINDS is home, warp, spawn, tpa, back, rtp.
        assertTrue(RankView.overrides(rank("vip").get(), "$").endsWith("cooldowns home none, rtp 2m"));
    }

    @Test
    void effectiveLimitsUseTheRankThenConfig() {
        List<String> vip = RankView.effective(rank("vip"), 6, BASE);
        assertEquals(List.of("Homes: 6", "Teleport warm-up: 1s",
                "Teleport cooldowns: home none, warp 5s, spawn 5s, tpa 10s, back 10s, rtp 2m",
                "/rtp cost: free"), vip);

        List<String> none = RankView.effective(Optional.empty(), 3, BASE);
        assertEquals(List.of("Homes: 3", "Teleport warm-up: 3s",
                "Teleport cooldowns: home 5s, warp 5s, spawn 5s, tpa 10s, back 10s, rtp 5m",
                "/rtp cost: $2.50"), none);
    }

    @Test
    void homesLimitComesFromTheCallerSoPermissionExtrasShow() {
        // The rank says 6 but a minecord.homes.12 permission makes it 12: the caller passes what /sethome enforces.
        assertEquals("Homes: 12", RankView.effective(rank("vip"), 12, BASE).get(0));
        assertEquals("Homes: unlimited", RankView.effective(rank("mvp"), -1, BASE).get(0));
    }

    @Test
    void zeroIsShownAsInstantNoneAndFree() {
        List<String> mvp = RankView.effective(rank("mvp"), -1, BASE);
        assertEquals("Teleport warm-up: instant", mvp.get(1));
        assertTrue(mvp.get(2).contains("home 5s"), "a rank that leaves a cooldown out keeps the config value");
    }

    @Test
    void playerViewShowsRankLimitsAndTheList() {
        List<String> lines = RankView.forPlayer(RANKS, rank("vip"), 6, BASE);
        assertEquals("Your rank: VIP", lines.get(0));
        assertEquals("Homes: 6", lines.get(1));
        assertEquals("Ranks, highest first:", lines.get(5));
        assertEquals("MVP: homes unlimited; warm-up instant", lines.get(6));
        assertTrue(lines.get(7).startsWith("VIP (you): homes 6"), lines.get(7));
        assertEquals("plain: no limit changes", lines.get(8));
        assertEquals("Member (default): no limit changes", lines.get(9));
        assertEquals(10, lines.size());
    }

    @Test
    void aPlayerWithNoRankIsToldSo() {
        List<String> lines = RankView.forPlayer(RANKS, Optional.empty(), 3, BASE);
        assertTrue(lines.get(0).startsWith("You have no rank"), lines.get(0));
        assertEquals("Homes: 3", lines.get(1));
        assertTrue(lines.stream().noneMatch(l -> l.contains("(you)")));
    }

    @Test
    void noRanksAtAllSaysSo() {
        assertEquals(List.of("No ranks are set up on this server."), RankView.forPlayer(RankSet.EMPTY, Optional.empty(), 3, BASE));
        assertEquals(List.of("No ranks are set up on this server."), RankView.catalogue(RankSet.EMPTY, Optional.empty(), "$"));
    }

    @Test
    void consoleListMarksTheDefaultAndNoOne() {
        List<String> lines = RankView.catalogue(RANKS, Optional.empty(), "$");
        assertEquals("Ranks, highest first:", lines.get(0));
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("Member (default):")));
        assertTrue(lines.stream().noneMatch(l -> l.contains("(you)")));
    }
}
