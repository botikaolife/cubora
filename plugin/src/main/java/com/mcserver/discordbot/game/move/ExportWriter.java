package com.mcserver.discordbot.game.move;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.ops.FileAccess;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Writes the exported tables as CSV or JSON files. Blocking. */
final class ExportWriter {

    private ExportWriter() { }

    /** Rows per table. */
    static Map<String, Integer> write(Database db, Path folder, boolean json) throws IOException {
        Files.createDirectories(folder);
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> t : MoveStore.exports().entrySet()) {
            List<Map<String, Object>> rows = db.query(t.getValue(), r -> {
                ResultSetMetaData m = r.getMetaData();
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= m.getColumnCount(); i++) row.put(m.getColumnLabel(i), r.getObject(i));
                return row;
            });
            Path file = folder.resolve(t.getKey() + (json ? ".json" : ".csv"));
            Files.writeString(file, json ? json(rows) : csv(rows), StandardCharsets.UTF_8);
            FileAccess.ownerOnly(file);
            out.put(t.getKey(), rows.size());
        }
        return out;
    }

    static String json(List<Map<String, Object>> rows) {
        DataArray all = DataArray.empty();
        for (Map<String, Object> row : rows) {
            DataObject o = DataObject.empty();
            row.forEach(o::put);
            all.add(o);
        }
        return all.toPrettyString();
    }

    static String csv(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(String.join(",", rows.get(0).keySet())).append('\n');
        for (Map<String, Object> row : rows) {
            boolean first = true;
            for (Object v : row.values()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(cell(v));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String cell(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (v instanceof Number) return s;
        // Text that a spreadsheet would run as a formula gets a quote in front.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return s.matches("[^\",\\r\\n]*") ? s : "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
