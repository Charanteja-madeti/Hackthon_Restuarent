package com.restaurant.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
class ApiGatewayLoadBalancingTest {
    private static final HttpServer FIRST_CATALOG_INSTANCE = startCatalogInstance("catalog-one");
    private static final HttpServer SECOND_CATALOG_INSTANCE = startCatalogInstance("catalog-two");

    @LocalServerPort
    private int gatewayPort;

    @Autowired
    private TestRestTemplate restTemplate;

    @DynamicPropertySource
    static void catalogInstances(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.catalog-service[0].uri",
                () -> instanceUri(FIRST_CATALOG_INSTANCE));
        registry.add(
                "spring.cloud.discovery.client.simple.instances.catalog-service[1].uri",
                () -> instanceUri(SECOND_CATALOG_INSTANCE));
    }

    @AfterAll
    static void stopCatalogInstances() {
        FIRST_CATALOG_INSTANCE.stop(0);
        SECOND_CATALOG_INSTANCE.stop(0);
    }

    @Test
    void catalogRouteDistributesRequestsAcrossDiscoveredInstances() {
        Set<String> instanceIds = new HashSet<>();

        for (int request = 0; request < 4; request++) {
            ResponseEntity<JsonNode> response = restTemplate.getForEntity(
                    "http://localhost:" + gatewayPort + "/api/catalog/instance",
                    JsonNode.class);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertTrue(response.getBody() != null);
            instanceIds.add(response.getBody().path("instanceId").asText());
        }

        assertEquals(Set.of("catalog-one", "catalog-two"), instanceIds);
    }

    private static HttpServer startCatalogInstance(String instanceId) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/catalog/instance", exchange -> {
                byte[] response = ("{\"instanceId\":\"" + instanceId + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(response);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not start the catalog test instance.", exception);
        }
    }

    private static String instanceUri(HttpServer server) {
        return "http://localhost:" + server.getAddress().getPort();
    }
}
