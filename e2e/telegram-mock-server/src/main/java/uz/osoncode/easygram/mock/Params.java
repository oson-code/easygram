package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads Bot API parameters the way Telegram accepts them — query string, form fields,
 * multipart (used for uploads and {@code setWebhook}) or a JSON body — and converts values.
 */
final class Params {

    private Params() {
    }

    static Map<String, Object> read(HttpServletRequest request, ObjectMapper mapper) throws IOException {
        Map<String, Object> params = new LinkedHashMap<>();
        String contentType = request.getContentType() == null ? "" : request.getContentType().toLowerCase();
        if (contentType.contains("application/json")) {
            byte[] body = request.getInputStream().readAllBytes();
            if (body.length > 0) {
                params.putAll(mapper.readValue(body, new TypeReference<Map<String, Object>>() { }));
            }
        }
        request.getParameterMap().forEach((name, values) -> params.putIfAbsent(name, values[0]));
        if (request instanceof MultipartHttpServletRequest multipart) {
            for (Map.Entry<String, MultipartFile> file : multipart.getFileMap().entrySet()) {
                params.put(file.getKey(), Map.of(
                        "file_name", String.valueOf(file.getValue().getOriginalFilename()),
                        "size", file.getValue().getSize()));
            }
        }
        return params;
    }

    static String str(Map<String, Object> params, String name) {
        Object value = params.get(name);
        return value == null ? null : String.valueOf(value);
    }

    static long longVal(Map<String, Object> params, String name, long fallback) {
        Object value = params.get(name);
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s && !s.isBlank()) return Long.parseLong(s.trim());
        return fallback;
    }

    static boolean bool(Map<String, Object> params, String name) {
        Object value = params.get(name);
        return value instanceof Boolean b ? b : value != null && Boolean.parseBoolean(String.valueOf(value));
    }

    /** Returns a JSON-object parameter, parsing it when it arrived as a string (form/multipart). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Map<String, Object> params, String name, ObjectMapper mapper) {
        Object value = params.get(name);
        if (value instanceof Map<?, ?> map) return (Map<String, Object>) map;
        if (value instanceof String s && s.trim().startsWith("{")) {
            try {
                return mapper.readValue(s, new TypeReference<Map<String, Object>>() { });
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }
}
