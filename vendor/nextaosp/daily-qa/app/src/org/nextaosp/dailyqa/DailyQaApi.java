package org.nextaosp.dailyqa;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public final class DailyQaApi {
    private static final int TIMEOUT_MS = 10_000;

    private DailyQaApi() {}

    public static JSONObject getToday() throws Exception {
        return get("/api/v1/qa/today");
    }

    public static JSONObject getFeatured() throws Exception {
        return get("/api/v1/qa/featured");
    }

    public static JSONObject getAnswers(String questionId) throws Exception {
        return get("/api/v1/qa/questions/" + URLEncoder.encode(questionId, "UTF-8") + "/answers");
    }

    public static JSONObject getMine(String deviceHash) throws Exception {
        return get("/api/v1/qa/mine?device_hash=" + URLEncoder.encode(deviceHash, "UTF-8"));
    }

    public static JSONObject submitQuestion(String deviceHash, String author, String content) throws Exception {
        JSONObject body = new JSONObject();
        body.put("device_hash", deviceHash);
        body.put("author_name", author);
        body.put("content", content);
        return post("/api/v1/qa/questions", body);
    }

    public static JSONObject submitAnswer(String questionId, String deviceHash, String author, String content) throws Exception {
        JSONObject body = new JSONObject();
        body.put("device_hash", deviceHash);
        body.put("author_name", author);
        body.put("content", content);
        return post("/api/v1/qa/questions/" + URLEncoder.encode(questionId, "UTF-8") + "/answers", body);
    }

    private static JSONObject get(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(DailyQaStore.getServerUrl() + path).openConnection();
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setRequestMethod("GET");
        try {
            int code = conn.getResponseCode();
            String resp = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) {
                throw new RuntimeException(parseError(resp, code));
            }
            return new JSONObject(resp);
        } finally {
            conn.disconnect();
        }
    }

    private static JSONObject post(String path, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(DailyQaStore.getServerUrl() + path).openConnection();
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try {
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            String resp = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code < 200 || code >= 300) {
                throw new RuntimeException(parseError(resp, code));
            }
            return new JSONObject(resp);
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String parseError(String resp, int code) {
        try {
            JSONObject obj = new JSONObject(resp);
            String err = obj.optString("error", "");
            if (!err.isEmpty()) return err;
        } catch (Exception ignored) {
        }
        return "HTTP " + code;
    }
}
