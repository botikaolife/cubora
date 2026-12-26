package com.mcserver.discordbot.game.skin;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/** Asks Mojang which skin the account with a name has. Never on the main thread. */
class SkinSource {

    /** The signed picture address, as Minecraft hands it on. {@link #NONE} when there is no such account. */
    record Skin(String value, String signature) {
        static final Skin NONE = new Skin("", "");
    }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");
    private static final String BY_NAME = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String BY_ID = "https://sessionserver.mojang.com/session/minecraft/profile/";
    private static final Duration PATIENCE = Duration.ofSeconds(5);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(PATIENCE).build();

    /** Whether an account can have this name at all. Names from Bedrock start with a dot. */
    static boolean possible(String name) {
        return NAME.matcher(name).matches();
    }

    /** @throws IOException when Mojang does not answer or has been asked too often, so it is worth another try later */
    Skin find(String name) throws IOException, InterruptedException {
        String account = get(BY_NAME + name);
        String id = account == null ? null : id(account);
        String profile = id == null ? null : get(BY_ID + id + "?unsigned=false");
        return profile == null ? Skin.NONE : skin(profile);
    }

    /** Null when there is nothing. */
    private String get(String address) throws IOException, InterruptedException {
        HttpResponse<String> answer = http.send(HttpRequest.newBuilder(URI.create(address)).timeout(PATIENCE).build(), HttpResponse.BodyHandlers.ofString());
        if (answer.statusCode() == 204 || answer.statusCode() == 404) return null;
        if (answer.statusCode() != 200) throw new IOException("Mojang answered " + answer.statusCode());
        return answer.body();
    }

    static String id(String account) throws IOException {
        try {
            String id = DataObject.fromJson(account).getString("id", "");
            return ID.matcher(id).matches() ? id : null;
        } catch (RuntimeException e) {
            throw new IOException("Mojang's answer can't be read", e);
        }
    }

    static Skin skin(String profile) throws IOException {
        try {
            DataArray all = DataObject.fromJson(profile).optArray("properties").orElse(DataArray.empty());
            for (int i = 0; i < all.length(); i++) {
                DataObject one = all.getObject(i);
                // Without a signature the game does not show it to others.
                if (one.getString("name", "").equals("textures") && one.hasKey("signature")) return new Skin(one.getString("value"), one.getString("signature"));
            }
            return Skin.NONE;
        } catch (RuntimeException e) {
            throw new IOException("Mojang's answer can't be read", e);
        }
    }
}
