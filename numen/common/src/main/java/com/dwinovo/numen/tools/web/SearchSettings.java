package com.dwinovo.numen.tools.web;

import com.dwinovo.numen.api.home.Home;
import com.dwinovo.numen.api.home.Homes;
import com.dwinovo.numen.api.store.JsonDoc;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * 联网搜索的服务器配置:{@code config/numen/server/search.json}。
 * <p>默认走 Bing(免 key,抓搜索结果页)。{@code engine} 写成 {@code custom} 时走自定义接口:
 * {@code protocol} 是 {@code openai}(POST {@code url},请求体 {@code {"query", "max_results"}})或
 * {@code messages}(Anthropic Messages 协议,带 {@code web_search} 服务端工具),{@code apiKey} 与 {@code model} 按接口需要填。
 */
public record SearchSettings(String engine, Custom custom) {

    public static final String FILE = "search.json";

    public enum Protocol {
        OPENAI, MESSAGES
    }

    /** 自定义搜索接口。 */
    public record Custom(Protocol protocol, String url, String apiKey, String model) {}

    static SearchSettings load() {
        Home home = Homes.serverHome();
        JsonDoc doc = new JsonDoc(home.file(FILE), JsonDoc.Format.of(1), home.io());
        try {
            JsonObject root = doc.read().orElse(null);
            if (root == null) {
                doc.write(defaults());
                return fallback();
            }
            String engine = string(root, "engine", "bing");
            JsonObject custom = root.get("custom") instanceof JsonObject object ? object : new JsonObject();
            String protocol = string(custom, "protocol", "openai");
            return new SearchSettings(engine, new Custom(
                    "messages".equalsIgnoreCase(protocol) ? Protocol.MESSAGES : Protocol.OPENAI,
                    string(custom, "url", ""),
                    string(custom, "apiKey", ""),
                    string(custom, "model", "")));
        } catch (RuntimeException unreadable) {
            return fallback();
        }
    }

    private static SearchSettings fallback() {
        return new SearchSettings("bing", new Custom(Protocol.OPENAI, "", "", ""));
    }

    private static String string(JsonObject object, String key, String missing) {
        return object.get(key) instanceof JsonPrimitive value && value.isString() ? value.getAsString() : missing;
    }

    private static JsonObject defaults() {
        JsonObject custom = new JsonObject();
        custom.addProperty("protocol", "openai");
        custom.addProperty("url", "");
        custom.addProperty("apiKey", "");
        custom.addProperty("model", "");
        JsonObject root = new JsonObject();
        root.addProperty("engine", "bing");
        root.add("custom", custom);
        return root;
    }
}
