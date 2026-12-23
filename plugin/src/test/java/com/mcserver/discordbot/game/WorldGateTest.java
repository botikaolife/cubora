package com.mcserver.discordbot.game;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.Collectors;
import java.util.Set;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.Test;

class WorldGateTest {

    static class Parent implements Listener {
        @EventHandler public void onJoin(PlayerJoinEvent e) { }
        @EventHandler public void onBreak(BlockBreakEvent e) { }
        public void notOne(BlockBreakEvent e) { }
    }

    static class Child extends Parent {
        @Override @EventHandler public void onBreak(BlockBreakEvent e) { }
    }

    @Test
    void findsHandlersOfParentsOnceEach() {
        assertEquals(Set.of("Parent.onJoin", "Child.onBreak"), WorldGate.handlers(Child.class).stream()
                .map(m -> m.getDeclaringClass().getSimpleName() + "." + m.getName()).collect(Collectors.toSet()));
    }
}
