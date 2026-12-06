package com.dwinovo.numen.tools.web;

import com.dwinovo.numen.script.ApiError;
import com.dwinovo.numen.script.ErrorKind;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 真正去网上找一次。Bing 抓结果页,自定义接口按 {@link SearchSettings.Protocol} 发请求。
 * 这里只做网络与解析,不碰世界也不碰她的身体;调用方在后台线程上跑它,结论再交回服务器线程。
 */
final class WebSearch {

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final Pattern BING_BLOCK = Pattern.compile("<li class=\"b_algo\".*?</li>", Pattern.DOTALL);
    private static final Pattern BING_LINK = Pattern.compile("<h2[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            Pattern.DOTALL);
    private static final Pattern BING_SNIPPET = Pattern.compile("<p[^>]*>(.*?)</p>", Pattern.DOTALL);
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");

    private WebSearch() {}

    static WebApi.Found search(SearchSettings settings, String query, int count) {
        if ("custom".equalsIgnoreCase(settings.engine())) {
            SearchSettings.Custom custom = settings.custom();
            if (custom.url() == null || custom.url().isBlank()) {
                throw new ApiError(ErrorKind.BAD_ARGUMENT,
                        "The custom search engine is selected but its url is empty.", null);
            }
            return custom(custom, query, count);
        }
        return new WebApi.Found("bing", query, bing(query, count));
    }

    // ==================== Bing ====================

    private static List<WebApi.Result> bing(String query, int count) {
        String url = "https://www.bing.com/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&count=" + count + "&setlang=zh-CN&mkt=zh-CN";
        String html = get(url, null, null);
        List<WebApi.Result> results = new ArrayList<>();
        Matcher block = BING_BLOCK.matcher(html);
        while (block.find() && results.size() < count) {
            String piece = block.group();
            Matcher link = BING_LINK.matcher(piece);
            if (!link.find()) {
                continue;
            }
            String title = text(link.group(2));
            String href = link.group(1);
            if (title.isEmpty() || href.isEmpty()) {
                continue;
            }
            String snippet = "";
            Matcher paragraph = BING_SNIPPET.matcher(piece);
            if (paragraph.find()) {
                snippet = text(paragraph.group(1));
            }
            results.add(new WebApi.Result(title, href, snippet));
        }
        return results;
    }

    private static String text(String html) {
        String stripped = TAGS.matcher(html).replaceAll("");
        return stripped.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&nbsp;", " ").replaceAll("\\s+", " ").strip();
    }

    // ==================== 自定义接口 ====================

    private static WebApi.Found custom(SearchSettings.Custom custom, String query, int count) {
        return switch (custom.protocol()) {
            case OPENAI -> new WebApi.Found("custom", query, openai(custom, query, count));
            case MESSAGES -> new WebApi.Found("custom", query, messages(custom, query, count));
        };
    }

    private static List<WebApi.Result> openai(SearchSettings.Custom custom, String query, int count) {
        JsonObject body = new JsonObject();
        body.addProperty("query", query);
        body.addProperty("max_results", count);
        JsonObject reply = post(custom.url(), custom.apiKey(), null, body.toString());
        JsonArray array = firstArray(reply, "results", "data", "items");
        if (array == null && reply.get("web") instanceof JsonObject web) {
            array = firstArray(web, "results", "data", "items");
        }
        if (array == null) {
            throw new ApiError(ErrorKind.FAILED,
                    "The custom search API answered without a results array.", null);
        }
        List<WebApi.Result> results = new ArrayList<>();
        for (JsonElement element : array) {
            if (results.size() >= count) {
                break;
            }
            if (element instanceof JsonObject item) {
                String title = firstString(item, "title", "name");
                String url = firstString(item, "url", "link", "href");
                String snippet = firstString(item, "summary", "snippet", "description", "content");
                if (!title.isEmpty() || !url.isEmpty()) {
                    results.add(new WebApi.Result(title, url, snippet));
                }
            }
        }
        return results;
    }

    private static List<WebApi.Result> messages(SearchSettings.Custom custom, String query, int count) {
        JsonObject message = new JsonObject();
        message.addProperty("role", "user");
        message.addProperty("content", "Search the web for: " + query);
        JsonArray messages = new JsonArray();
        messages.add(message);

        JsonObject tool = new JsonObject();
        tool.addProperty("type", "web_search_20250305");
        tool.addProperty("name", "web_search");
        tool.addProperty("max_uses", 1);
        JsonArray tools = new JsonArray();
        tools.add(tool);

        JsonObject body = new JsonObject();
        if (custom.model() != null && !custom.model().isBlank()) {
            body.addProperty("model", custom.model());
        }
        body.addProperty("max_tokens", 1024);
        body.add("messages", messages);
        body.add("tools", tools);

        JsonObject reply = post(custom.url(), custom.apiKey(), "2023-06-01", body.toString());
        List<WebApi.Result> results = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (reply.get("content") instanceof JsonArray content) {
            for (JsonElement element : content) {
                if (!(element instanceof JsonObject block)) {
                    continue;
                }
                String type = firstString(block, "type");
                if ("web_search_tool_result".equals(type) && block.get("content") instanceof JsonArray found) {
                    for (JsonElement entry : found) {
                        if (entry instanceof JsonObject item) {
                            String title = firstString(item, "title");
                            String url = firstString(item, "url");
                            if (url.isEmpty() || !seen.add(url)) {
                                continue;
                            }
                            results.add(new WebApi.Result(title, url, firstString(item, "snippet", "summary")));
                            if (results.size() >= count) {
                                return results;
                            }
                        }
                    }
                }
            }
            for (JsonElement element : content) {
                if (element instanceof JsonObject block && "text".equals(firstString(block, "type"))) {
                    String answer = firstString(block, "text");
                    if (!answer.isEmpty()) {
                        results.add(new WebApi.Result("answer", "", answer));
                    }
                    break;
                }
            }
        }
        return results;
    }

    // ==================== 网络 ====================

    private static String get(String url, String authorization, String anthropicVersion) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", UA)
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .GET();
        if (authorization != null && !authorization.isBlank()) {
            builder.header("Authorization", "Bearer " + authorization);
        }
        if (anthropicVersion != null) {
            builder.header("anthropic-version", anthropicVersion);
        }
        return send(builder.build());
    }

    private static JsonObject post(String url, String apiKey, String anthropicVersion, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", UA)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (apiKey != null && !apiKey.isBlank()) {
            if (anthropicVersion != null) {
                builder.header("x-api-key", apiKey);
                builder.header("anthropic-version", anthropicVersion);
            } else {
                builder.header("Authorization", "Bearer " + apiKey);
            }
        }
        String reply = send(builder.build());
        try {
            return JsonParser.parseString(reply).getAsJsonObject();
        } catch (RuntimeException notJson) {
            throw new ApiError(ErrorKind.FAILED, "The custom search API did not answer with JSON.", null);
        }
    }

    private static String send(HttpRequest request) {
        try {
            HttpResponse<String> response = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build()
                    .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String hint = response.statusCode() == 401 || response.statusCode() == 403
                        ? "Check the apiKey in config/numen/server/search.json."
                        : "Check the server's network and the search settings in config/numen/server/search.json.";
                throw new ApiError(ErrorKind.FAILED,
                        "The search endpoint answered HTTP " + response.statusCode() + ".", hint);
            }
            return response.body();
        } catch (IOException failed) {
            throw new ApiError(ErrorKind.FAILED, "The search request failed: " + failed.getMessage(),
                    "Check the server's network and the search settings in config/numen/server/search.json.");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ApiError(ErrorKind.INTERRUPTED, "The search was interrupted.", null);
        }
    }

    // ==================== JSON ====================

    private static JsonArray firstArray(JsonObject object, String... keys) {
        for (String key : keys) {
            if (object.get(key) instanceof JsonArray array) {
                return array;
            }
        }
        return null;
    }

    private static String firstString(JsonObject object, String... keys) {
        for (String key : keys) {
            if (object.get(key) instanceof JsonElement element && element.isJsonPrimitive()) {
                return element.getAsString();
            }
        }
        return "";
    }
}
