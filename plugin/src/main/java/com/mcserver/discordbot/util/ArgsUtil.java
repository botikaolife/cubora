package com.mcserver.discordbot.util;

import java.util.Arrays;

public class ArgsUtil {

    public static String joinFrom(String[] args, int startIndex) {
        if (args.length <= startIndex) return "";
        return String.join(" ", Arrays.copyOfRange(args, startIndex, args.length));
    }
}
