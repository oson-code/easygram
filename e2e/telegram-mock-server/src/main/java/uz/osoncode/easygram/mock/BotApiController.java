package uz.osoncode.easygram.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/**
 * The Bot API endpoint: {@code /bot{token}/{method}} (and the test-environment variant
 * {@code /bot{token}/test/{method}}), GET or POST, JSON / form / multipart parameters.
 */
@RestController
class BotApiController {

    private final TelegramApi api;
    private final ObjectMapper mapper;

    BotApiController(TelegramApi api, ObjectMapper mapper) {
        this.api = api;
        this.mapper = mapper;
    }

    @RequestMapping(path = {"/bot{token}/{method}", "/bot{token}/test/{method}"},
            method = {RequestMethod.GET, RequestMethod.POST})
    ResponseEntity<Map<String, Object>> call(@PathVariable String token, @PathVariable String method,
                                             HttpServletRequest request) throws IOException, InterruptedException {
        if (!token.contains(":")) {
            return ResponseEntity.status(401).body(ApiResult.error(401, "Unauthorized", null).body());
        }
        ApiResult result = api.call(token, method, Params.read(request, mapper));
        return ResponseEntity.status(result.httpStatus()).body(result.body());
    }
}
