package com.acme.itsupport.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

/**
 * Application settings. Values are resolved in this order (later wins):
 * classpath application.properties -> ./.env file -> OS environment variables.
 */
public final class AppConfig {

    private final Properties values;

    private AppConfig(Properties values) {
        this.values = values;
    }

    public static AppConfig load() {
        return load(Path.of(".env"), System.getenv());
    }

    public static AppConfig load(Path dotEnv, Map<String, String> environment) {
        Properties props = new Properties();
        try (InputStream in = AppConfig.class.getResourceAsStream("/application.properties")) {
            if (in != null) {
                props.load(in);
            }
            if (Files.exists(dotEnv)) {
                for (String line : Files.readAllLines(dotEnv)) {
                    putDotEnvLine(props, line);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read configuration", e);
        }
        environment.forEach((key, value) -> {
            if (props.containsKey(key) || key.equals("OPENAI_API_KEY")) {
                props.setProperty(key, value);
            }
        });
        return new AppConfig(props);
    }

    private static void putDotEnvLine(Properties props, String line) {
        String trimmed = line.trim();
        int eq = trimmed.indexOf('=');
        if (trimmed.isEmpty() || trimmed.startsWith("#") || eq < 1) {
            return;
        }
        String value = trimmed.substring(eq + 1).trim().replaceAll("^\"|\"$", "");
        props.setProperty(trimmed.substring(0, eq).trim(), value);
    }

    public String get(String key) {
        return values.getProperty(key, "");
    }

    public int getInt(String key) {
        return Integer.parseInt(get(key));
    }

    public double getDouble(String key) {
        return Double.parseDouble(get(key));
    }

    public Path path(String key) {
        return Path.of(get(key));
    }

    public String openAiApiKey() {
        return get("OPENAI_API_KEY");
    }

    public boolean hasOpenAiKey() {
        String key = openAiApiKey();
        return !key.isBlank() && !key.startsWith("sk-your");
    }
}
