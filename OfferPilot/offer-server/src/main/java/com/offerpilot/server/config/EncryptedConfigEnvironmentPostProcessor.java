package com.offerpilot.server.config;

import com.offerpilot.common.utils.ConfigCryptoUtil;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Spring Boot 启动早期自动扫描并解密所有 ENC(...) 格式的敏感配置项（数据库密码、Redis 密码、JWT 密钥、AI API Key）。
 */
public class EncryptedConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String masterKey = resolveMasterKey(environment);
        Map<String, Object> decrypted = new LinkedHashMap<>();

        for (PropertySource<?> source : environment.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) continue;
            for (String name : enumerable.getPropertyNames()) {
                if (decrypted.containsKey(name)) continue;
                Object raw;
                try {
                    raw = source.getProperty(name);
                } catch (Exception ignored) {
                    continue;
                }
                if (raw instanceof String str && ConfigCryptoUtil.isEncrypted(str.trim())) {
                    decrypted.put(name, ConfigCryptoUtil.decrypt(str.trim(), masterKey));
                }
            }
        }

        if (!decrypted.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("offerpilotDecryptedSecrets", decrypted));
        }
    }

    private String resolveMasterKey(ConfigurableEnvironment env) {
        String key = env.getProperty("CONFIG_MASTER_KEY");
        if (key == null || key.isBlank()) {
            key = env.getProperty("config.master-key");
        }
        if (key == null || key.isBlank()) {
            key = System.getenv("CONFIG_MASTER_KEY");
        }
        return key;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
