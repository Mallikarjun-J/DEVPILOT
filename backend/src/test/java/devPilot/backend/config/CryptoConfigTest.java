package devPilot.backend.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CryptoConfigTest {

    private final CryptoConfig config = new CryptoConfig();

    @Test
    void failsFastOnBlankOrPlaceholderSecrets() {
        assertThrows(IllegalStateException.class, () -> config.tokenEncryptor("", "5c0744940b5c369b"));
        assertThrows(IllegalStateException.class, () -> config.tokenEncryptor("   ", "5c0744940b5c369b"));
        assertThrows(IllegalStateException.class, () ->
                config.tokenEncryptor("devpilot-change-me-secret-token-key", "5c0744940b5c369b"));
        assertThrows(IllegalStateException.class, () -> config.tokenEncryptor("strong-secret-value", ""));
    }

    @Test
    void buildsEncryptorWhenValidSecretsProvided() {
        assertNotNull(config.tokenEncryptor("strong-secret-value", "5c0744940b5c369b"));
    }
}
