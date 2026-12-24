package com.mcserver.discordbot.game.lang;

import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;

import java.io.IOException;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Translates what the bot sends to Discord: messages, embeds, buttons, forms and the descriptions of commands. It works
 * on the finished request, so no command needs to know about languages. Names that code looks things up by (command
 * names, custom ids, channel and role names) are never touched, and neither is relayed player chat.
 */
public final class DiscordWords implements Interceptor {

    /** Where text for people is sent: replies, messages, follow-ups and command lists. */
    private static final Pattern TEXT_ENDPOINTS = Pattern.compile(
            ".*/(interactions/[^/]+/[^/]+/callback|channels/[^/]+/messages(/[^/]+)?|webhooks/[^/]+/[^/]+(/messages/[^/]+)?|applications/[^/]+/(guilds/[^/]+/)?commands(/[^/]+)?)");

    private static volatile UnaryOperator<String> words;

    /** Null while the language module is off. */
    static void use(UnaryOperator<String> now) {
        words = now;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        UnaryOperator<String> say = words;
        RequestBody body = request.body();
        if (say != null && body != null && body.contentType() != null && "json".equals(body.contentType().subtype())
                && TEXT_ENDPOINTS.matcher(request.url().encodedPath()).matches()) {
            Buffer buffer = new Buffer();
            body.writeTo(buffer);
            String json = buffer.readUtf8();
            String said = rewrite(json, request.url().encodedPath().contains("/commands"), say);
            request = request.newBuilder().method(request.method(), RequestBody.create(said, body.contentType())).build();
        }
        return chain.proceed(request);
    }

    /** The request's JSON with its texts translated; unchanged when it can't be read. */
    static String rewrite(String json, boolean commands, UnaryOperator<String> say) {
        try {
            if (json.startsWith("[")) {
                DataArray all = DataArray.fromJson(json);
                for (int i = 0; i < all.length(); i++) walk(all.getObject(i), "", commands, say);
                return all.toString();
            }
            DataObject one = DataObject.fromJson(json);
            if (one.hasKey("username")) return json; // a player's chat, sent under their name
            walk(one, "", commands, say);
            return one.toString();
        } catch (RuntimeException e) {
            return json;
        }
    }

    private static void walk(DataObject o, String parent, boolean commands, UnaryOperator<String> say) {
        for (String key : o.keys().toArray(String[]::new)) {
            Object value = o.toMap().get(key);
            if (value instanceof String text) {
                int max = limit(key, parent, commands);
                if (max == 0) continue;
                String said = lines(text, say);
                // Discord refuses the whole message when one text is too long.
                if (!said.equals(text)) o.put(key, said.length() <= max ? said : said.substring(0, max - 1) + "…");
            } else if (value instanceof java.util.Map<?, ?>) {
                walk(o.getObject(key), key, commands, say);
            } else if (value instanceof java.util.List<?> list && !list.isEmpty() && list.get(0) instanceof java.util.Map<?, ?>) {
                DataArray items = o.getArray(key);
                for (int i = 0; i < items.length(); i++) walk(items.getObject(i), key, commands, say);
            }
        }
    }

    /** The most characters Discord takes there, or 0 when that value is not a text for people. */
    private static int limit(String key, String parent, boolean commands) {
        if (commands) return key.equals("description") ? 100 : 0;
        return switch (key) {
            case "content" -> 2000;
            case "title" -> parent.equals("data") ? 45 : 256;
            case "description" -> parent.equals("options") ? 100 : 4096;
            case "name" -> parent.equals("fields") ? 256 : 0;
            case "value" -> parent.equals("fields") ? 1024 : 0;
            case "text" -> parent.equals("footer") ? 2048 : 0;
            case "label" -> 45;
            case "placeholder" -> 100;
            default -> 0;
        };
    }

    /** As a whole where there is an entry for it, else line by line. */
    private static String lines(String text, UnaryOperator<String> say) {
        String whole = say.apply(text);
        if (!whole.equals(text) || text.indexOf('\n') < 0) return whole;
        String[] parts = text.split("\n", -1);
        for (int i = 0; i < parts.length; i++) parts[i] = say.apply(parts[i]);
        return String.join("\n", parts);
    }
}
