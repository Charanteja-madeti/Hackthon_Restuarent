package com.restaurant.catalog;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InstanceController {
    private final String applicationName;
    private final String port;

    public InstanceController(
            @Value("${spring.application.name}") String applicationName,
            @Value("${server.port}") String port) {
        this.applicationName = applicationName;
        this.port = port;
    }

    @GetMapping("/api/catalog/instance")
    public Map<String, String> getInstance() {
        return Map.of(
                "service", applicationName,
                "instanceId", applicationName + ":" + port,
                "port", port);
    }
}
