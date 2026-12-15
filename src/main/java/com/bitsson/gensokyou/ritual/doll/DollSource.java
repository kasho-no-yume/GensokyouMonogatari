package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;

/** Limit nesting before Gson materialises a submitted draft, even inside unknown fields. */
public final class DollSource {
    private DollSource() {}

    // Gson's tree parser accepts unquoted names and silently overwrites duplicate keys.
    // Reject ambiguous documents before relying on a declaration or a dispatch envelope.
    static void checkDocument(String source) {
        try (var reader = new JsonReader(new StringReader(source))) {
            checkValue(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("graph_format");
        } catch (IOException | IllegalStateException error) { throw new IllegalArgumentException("graph_format"); }
    }

    private static void checkValue(JsonReader reader, int depth) throws IOException {
        if (depth > 16) throw new IllegalArgumentException("graph_format");
        switch (reader.peek()) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                var names = new HashSet<String>();
                while (reader.hasNext()) {
                    if (!names.add(reader.nextName())) throw new IllegalArgumentException("graph_format");
                    checkValue(reader, depth + 1);
                }
                reader.endObject();
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                while (reader.hasNext()) checkValue(reader, depth + 1);
                reader.endArray();
            }
            case NUMBER, STRING, BOOLEAN, NULL -> reader.skipValue();
            default -> throw new IllegalArgumentException("graph_format");
        }
    }

    static JsonObject snapshot(String source, int maxBytes) {
        if (DollTaskGraph.bytes(source) > maxBytes) throw new IllegalArgumentException("value_limit");
        checkDocument(source);
        return JsonParser.parseString(source).getAsJsonObject();
    }

    public static JsonObject parse(String source) {
        if (source == null || source.length() > DollTaskGraph.MAX_DOCUMENT_BYTES) throw new IllegalArgumentException("程序文本过长");
        boolean string = false, escaped = false;
        int depth = 0;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (string) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') string = false;
            } else if (c == '"') string = true;
            else if (c == '[' || c == '{') {
                if (++depth > 40) throw new IllegalArgumentException("积木嵌套过深");
            } else if (c == ']' || c == '}') {
                if (--depth < 0) throw new IllegalArgumentException("程序括号不匹配");
            }
        }
        if (depth != 0 || string) throw new IllegalArgumentException("程序结构不完整");
        var value = JsonParser.parseString(source);
        if (!value.isJsonObject()) throw new IllegalArgumentException("无效的程序格式");
        return value.getAsJsonObject();
    }
}
