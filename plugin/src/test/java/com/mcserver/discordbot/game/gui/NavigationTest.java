package com.mcserver.discordbot.game.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavigationTest {

    @Test
    void pageCountHandlesEmptyExactAndPartialPages() {
        assertEquals(1, Paging.pageCount(0, 45));
        assertEquals(1, Paging.pageCount(45, 45));
        assertEquals(2, Paging.pageCount(46, 45));
        assertEquals(3, Paging.pageCount(91, 45));
        assertEquals(1, Paging.pageCount(-5, 45));
        assertThrows(IllegalArgumentException.class, () -> Paging.pageCount(10, 0));
    }

    @Test
    void clampKeepsPageInRange() {
        assertEquals(0, Paging.clamp(-3, 4));
        assertEquals(3, Paging.clamp(9, 4));
        assertEquals(2, Paging.clamp(2, 4));
        assertEquals(0, Paging.clamp(5, 0));
    }

    @Test
    void startIsFirstIndexOfPage() {
        assertEquals(0, Paging.start(0, 45));
        assertEquals(90, Paging.start(2, 45));
        assertEquals(0, Paging.start(-1, 45));
    }

    @Test
    void backReturnsToPreviousPageAndStopsAtRoot() {
        NavStack<String> stack = new NavStack<>();
        stack.reset("main");
        assertFalse(stack.canGoBack());
        assertNull(stack.back());
        assertEquals("main", stack.current());

        stack.push("settings");
        stack.push("economy");
        assertEquals(3, stack.depth());
        assertTrue(stack.canGoBack());
        assertEquals("settings", stack.back());
        assertEquals("main", stack.back());
        assertNull(stack.back());
        assertEquals("main", stack.current());
    }

    @Test
    void resetDiscardsTheOldChain() {
        NavStack<String> stack = new NavStack<>();
        stack.reset("a");
        stack.push("b");
        stack.reset("c");
        assertEquals(1, stack.depth());
        assertEquals("c", stack.current());
    }

    @Test
    void depthIsCappedAndOldestPageIsDropped() {
        NavStack<Integer> stack = new NavStack<>();
        stack.reset(0);
        for (int i = 1; i <= NavStack.MAX_DEPTH + 10; i++) stack.push(i);
        assertEquals(NavStack.MAX_DEPTH, stack.depth());
        assertEquals(NavStack.MAX_DEPTH + 10, stack.current());
        Integer last = null;
        while (stack.canGoBack()) last = stack.back();
        assertEquals(11, last); // pages 0..10 were dropped
    }
}
