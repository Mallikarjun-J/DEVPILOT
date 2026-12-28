package devPilot.backend.exceptions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void hidesInternalExceptionDetailsAndIncludesCorrelationRequestId() {
        ResponseEntity<Map<String, Object>> response =
                handler.handleGeneric(new RuntimeException("SQL ERROR: password=SUPER_SECRET_VALUE"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        String message = String.valueOf(body.get("message"));
        String requestId = String.valueOf(body.get("requestId"));

        assertFalse(message.contains("SUPER_SECRET_VALUE"));
        assertFalse(message.contains("SQL ERROR"));
        assertFalse(requestId.isBlank());
        assertTrue(message.contains(requestId));
    }
}
