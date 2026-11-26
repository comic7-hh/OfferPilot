package com.offerpilot.server.config;

import com.offerpilot.common.utils.ConfigCryptoUtil;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Spring Boot 启动早期自动扫描并解密所有 ENC(...) 格式的敏感配置项。
 * 针对来自 SystemEnvironment 的环境变量使用 SystemEnvironmentPropertySource 包装，
 * 确保 Spring Boot 3 的 Binder 松散绑定（如 SPRING_DATASOURCE_PASSWORD -> spring.datasource.password）
 * 优先命中解密后的明文。
 */
public class EncryptedConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String masterKey = resolveMasterKey(environment);
        Map<String, Object> decryptedEnv = new LinkedHashMap<>();
        Map<String, Object> decryptedProps = new LinkedHashMap<>();

        for (PropertySource<?> source : environment.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) continue;
            boolean isSystemEnv = source instanceof SystemEnvironmentPropertySource;
            for (String name : enumerable.getPropertyNames()) {
                Object raw;
                try {
                    raw = source.getProperty(name);
                } catch (Exception ignored) {
                    continue;
                }
                if (raw instanceof String str && ConfigCryptoUtil.isEncrypted(str.trim())) {
                    String plain = ConfigCryptoUtil.decrypt(str.trim(), masterKey);
                    if (isSystemEnv) {
                        decryptedEnv.putIfAbsent(name, plain);
                    } else {
                        decryptedProps.putIfAbsent(name, plain);
                    }
                }
            }
        }

        if (!decryptedProps.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("offerpilotDecryptedProps", decryptedProps));
        }
        if (!decryptedEnv.isEmpty()) {
            environment.getPropertySources().addFirst(
                    new SystemEnvironmentPropertySource("offerpilotDecryptedEnv", decryptedEnv)
            );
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
