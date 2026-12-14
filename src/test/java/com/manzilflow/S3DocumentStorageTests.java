package com.manzilflow;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.manzilflow.document.service.S3DocumentStorage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Runs the real S3 client against a stand-in server. */
class S3DocumentStorageTests {

    @Test
    void storesReadsAndDeletesWithPathStyleKeys() throws Exception {
        List<String> requests = new ArrayList<>();
        byte[] content = "proof".getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String method = exchange.getRequestMethod();
            requests.add(method + " " + exchange.getRequestURI().getPath());
            if (method.equals("GET")) {
                exchange.sendResponseHeaders(200, content.length);
                exchange.getResponseBody().write(content);
            } else {
                exchange.sendResponseHeaders(method.equals("DELETE") ? 204 : 200, -1);
            }
            exchange.close();
        });
        server.start();
        System.setProperty("aws.accessKeyId", "test-key");
        System.setProperty("aws.secretAccessKey", "test-secret");
        try {
            S3DocumentStorage storage = new S3DocumentStorage(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "ap-southeast-1", "docs");

            String name = storage.store(7L, ".pdf", content);
            assertArrayEquals(content, storage.load(7L, name).getContentAsByteArray());
            storage.delete(7L, name);

            assertEquals(List.of("PUT /docs/7/" + name, "GET /docs/7/" + name,
                    "DELETE /docs/7/" + name), requests);
        } finally {
            System.clearProperty("aws.accessKeyId");
            System.clearProperty("aws.secretAccessKey");
            server.stop(0);
        }
    }
}
