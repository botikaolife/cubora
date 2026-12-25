package com.mcserver.discordbot.bridge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleScrubberTest {

    private static String scrub(String line) {
        return ConsoleScrubber.scrub(line, List.of("my-own-secret-token"));
    }

    @Test
    void ipv4AddressesGo() {
        assertEquals("Steve[/<ip>] logged in", scrub("Steve[/203.0.113.7:51234] logged in"));
        assertEquals("Banned IP <ip>.", scrub("Banned IP 10.0.0.1."));
        assertEquals("Paper 1.20.4 on 1.21.11", scrub("Paper 1.20.4 on 1.21.11"));
    }

    @Test
    void ipv6AddressesGo() {
        for (String address : List.of("::1", "fe80::1ff:fe23:4567:890a", "2001:db8::", "2001:0db8:0000:0000:0000:ff00:0042:8329",
                "0:0:0:0:0:0:0:1", "::ffff:192.0.2.128", "fe80::1%eth0")) {
            String out = scrub("Steve[/[" + address + "]:25565] logged in");
            assertTrue(out.contains("<ip>"), out);
            assertFalse(out.contains(address), out);
        }
        assertEquals("from <ip> now", scrub("from 2001:db8::8a2e:370:7334 now"));
    }

    @Test
    void timesAndCodeAreNotAddresses() {
        for (String line : List.of("[12:34:56 INFO] Done", "std::vector and Foo::bar", "ratio 1:2:3", "at com.example.Main.run(Main.java:42)")) {
            assertEquals(line, scrub(line));
        }
    }

    @Test
    void passwordsAndCodesGo() {
        assertEquals("Steve issued server command: /login ***", scrub("Steve issued server command: /login hunter2"));
        assertEquals("Steve issued server command: /authme:register ***", scrub("Steve issued server command: /authme:register pw pw"));
        assertEquals("/l ***", scrub("/l hunter2"));
        assertEquals("x: /changepassword ***", scrub("x: /changepassword old new"));
        assertEquals("x: /link ***", scrub("x: /link 123456"));
        assertEquals("Your link code is ***", scrub("Your link code is 482913"));
        assertEquals("password: ***", scrub("password: hunter2"));
        assertEquals("secret=***", scrub("secret=abcdef"));
        assertEquals("using ***", scrub("using my-own-secret-token"));
        assertEquals("***", scrub("MTAxMjM0NTY3ODkwMTIzNDU2" + ".GaBcDe." + "abcdefghijklmnopqrstuvwxyz0123456789AB"));
        assertEquals("/list", scrub("/list"));
    }

    @Test
    void privateMessagesAreNotShown() {
        assertEquals("a issued server command: /msg Bob ***", scrub("a issued server command: /msg Bob my secret plan"));
        assertEquals("a issued server command: /r ***", scrub("a issued server command: /r see you"));
    }

    @Test
    void linesAreBatchedIntoCodeBlocksThatFit() {
        ConsoleBuffer buffer = new ConsoleBuffer();
        for (int i = 0; i < 100; i++) buffer.add("line " + i + " " + "x".repeat(100));
        buffer.add("a ``` b\nsecond");
        int messages = 0;
        String all = "";
        for (String m = buffer.take(); m != null; m = buffer.take()) {
            assertTrue(m.length() <= 2000);
            assertTrue(m.startsWith("```\n") && m.endsWith("```"));
            all += m;
            messages++;
        }
        assertTrue(messages > 1);
        assertTrue(all.contains("a ''' b\nsecond"));
        for (int i = 0; i < ConsoleBuffer.MAX_WAITING + 5; i++) buffer.add("y");
        assertTrue(buffer.take().contains("(5 lines left out"));
        buffer.clear();
        assertNull(buffer.take());
    }
}
