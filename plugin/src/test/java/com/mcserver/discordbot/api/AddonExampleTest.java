package com.mcserver.discordbot.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The addon people copy from {@code examples/addon} has to ask for the Cubora that is here. */
class AddonExampleTest {

    private static String first(Path file, String tag) throws IOException {
        Matcher m = Pattern.compile("<" + tag + ">([^<]+)</" + tag + ">").matcher(Files.readString(file));
        return m.find() ? m.group(1) : null;
    }

    @Test
    void exampleAsksForThisVersion() throws IOException {
        assertEquals(first(Path.of("pom.xml"), "version"), first(Path.of("../examples/addon/pom.xml"), "cubora.version"),
                "Put the new version in examples/addon/pom.xml too");
    }
}
