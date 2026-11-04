package com.cdtn.tickethub.infra;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Xác định instance một lần lúc khởi động.
 * Thứ tự: app.instance-id (nếu đặt) → EC2 metadata (IMDSv2) → hostname → "local".
 */
@Slf4j
@Configuration
public class InstanceInfoConfig {

    private static final String IMDS = "http://169.254.169.254/latest";
    private static final Duration TIMEOUT = Duration.ofSeconds(1);

    @Bean
    public InstanceInfo instanceInfo(@Value("${app.instance-id:}") String override) {
        if (!override.isBlank()) {
            return log(new InstanceInfo(override, "local"), "app.instance-id");
        }
        InstanceInfo fromEc2 = fromImds();
        if (fromEc2 != null) {
            return log(fromEc2, "EC2 metadata");
        }
        return log(new InstanceInfo(hostname(), "local"), "hostname");
    }

    private static InstanceInfo fromImds() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        try {
            String token = http.send(HttpRequest.newBuilder(URI.create(IMDS + "/api/token"))
                            .timeout(TIMEOUT)
                            .header("X-aws-ec2-metadata-token-ttl-seconds", "21600")
                            .PUT(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            String id = get(http, token, "/meta-data/instance-id");
            String az = get(http, token, "/meta-data/placement/availability-zone");
            return new InstanceInfo(id, az);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            // Không chạy trên EC2
            return null;
        }
    }

    private static String get(HttpClient http, String token, String path) throws Exception {
        HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(IMDS + path))
                        .timeout(TIMEOUT)
                        .header("X-aws-ec2-metadata-token", token)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw new IllegalStateException("IMDS " + path + " -> " + res.statusCode());
        }
        return res.body().trim();
    }

    private static String hostname() {
        String env = System.getenv("HOSTNAME");
        if (env != null && !env.isBlank()) {
            return env;
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "local";
        }
    }

    private static InstanceInfo log(InstanceInfo info, String source) {
        log.info("Instance: {} ({}), nguồn: {}", info.id(), info.az(), source);
        return info;
    }
}
