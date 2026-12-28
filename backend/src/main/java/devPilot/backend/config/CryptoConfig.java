package devPilot.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;

@Configuration
public class CryptoConfig {

    private static final String INSECURE_PLACEHOLDER = "devpilot-change-me-secret-token-key";

    @Bean
    TextEncryptor tokenEncryptor(
            @Value("${app.token-encryptor-password}") String password,
            @Value("${app.token-encryptor-salt}") String salt) {
        if (password == null || password.isBlank() || INSECURE_PLACEHOLDER.equals(password.trim())) {
            throw new IllegalStateException(
                    "app.token-encryptor-password (ENCRYPTION_PASSWORD) must be set to a non-default secret");
        }
        if (salt == null || salt.isBlank()) {
            throw new IllegalStateException(
                    "app.token-encryptor-salt (ENCRYPTION_SALT) must be set to a valid hex salt");
        }
        return Encryptors.text(password, salt);
    }
}
