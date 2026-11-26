package com.offerpilot.server.service;

import com.offerpilot.common.utils.ConfigCryptoUtil;
import com.offerpilot.server.config.EncryptedConfigEnvironmentPostProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfigCryptoUtilTest {

    @Test
    void encryptAndDecryptRoundTripWithUniqueIv() {
        String masterKey = "my-super-secret-master-key-2026";
        String plain = "sk-demo-api-key-9876543210";

        String enc1 = ConfigCryptoUtil.encrypt(plain, masterKey);
        String enc2 = ConfigCryptoUtil.encrypt(plain, masterKey);

        assertTrue(ConfigCryptoUtil.isEncrypted(enc1));
        assertNotEquals(enc1, enc2, "每次加密应使用独立随机 IV");
        assertEquals(plain, ConfigCryptoUtil.decrypt(enc1, masterKey));
        assertEquals(plain, ConfigCryptoUtil.decrypt(enc2, masterKey));
        assertThrows(IllegalStateException.class, () -> ConfigCryptoUtil.decrypt(enc1, "wrong-key"));
    }

    @Test
    void environmentPostProcessorAutoDecryptsEncValues() {
        String masterKey = "unit-test-master-key";
        String encDbPwd = ConfigCryptoUtil.encrypt("db_secret_pwd", masterKey);
        String encApiKey = ConfigCryptoUtil.encrypt("sk-live-secret-key", masterKey);

        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("mockEnv", Map.of(
                "CONFIG_MASTER_KEY", masterKey,
                "SPRING_DATASOURCE_PASSWORD", encDbPwd,
                "AI_PROXY_API_KEY", encApiKey,
                "PLAIN_CONFIG", "hello"
        )));

        new EncryptedConfigEnvironmentPostProcessor().postProcessEnvironment(env, null);

        assertEquals("db_secret_pwd", env.getProperty("SPRING_DATASOURCE_PASSWORD"));
        assertEquals("sk-live-secret-key", env.getProperty("AI_PROXY_API_KEY"));
        assertEquals("hello", env.getProperty("PLAIN_CONFIG"));
    }
}
