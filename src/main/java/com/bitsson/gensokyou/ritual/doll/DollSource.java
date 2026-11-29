package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Limit nesting before Gson materialises a submitted draft, even inside unknown fields. */
public final class DollSource {
    private DollSource() {}

    public static JsonObject parse(String source) {
        if (source == null || source.length() > 8192) throw new IllegalArgumentException("程序文本过长");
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
