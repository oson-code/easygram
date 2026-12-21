package uz.osoncode.easygram.mock;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A Bot API response: HTTP status plus the standard {@code {"ok": ..., ...}} envelope.
 */
record ApiResult(int httpStatus, Map<String, Object> body) {

    static ApiResult ok(Object result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("result", result);
        return new ApiResult(200, body);
    }

    static ApiResult error(int code, String description, Integer retryAfter) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", false);
        body.put("error_code", code);
        body.put("description", description);
        if (retryAfter != null) {
            body.put("parameters", Map.of("retry_after", retryAfter));
        }
        return new ApiResult(code, body);
    }

    static ApiResult badRequest(String what) {
        return error(400, "Bad Request: " + what, null);
    }

    boolean ok() {
        return Boolean.TRUE.equals(body.get("ok"));
    }

    Object result() {
        return body.get("result");
    }
}
