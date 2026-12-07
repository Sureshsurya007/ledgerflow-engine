package com.ledgerflow.api;

import com.ledgerflow.model.Account;
import com.ledgerflow.service.LedgerService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LedgerHttpServer {
    private final LedgerService ledger;
    private final HttpServer server;

    public LedgerHttpServer(LedgerService ledger, int port) throws IOException {
        this.ledger = ledger;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        registerRoutes();
    }

    private void registerRoutes() {
        server.createContext("/health", ex -> sendJson(ex, 200, "{\"status\":\"ok\",\"engine\":\"ledgerflow\"}"));
        server.createContext("/accounts", this::handleAccounts);
        server.createContext("/transfer", this::handleTransfer);
    }

    private void handleAccounts(HttpExchange ex) throws IOException {
        if ("GET".equals(ex.getRequestMethod())) {
            String path = ex.getRequestURI().getPath();
            String[] parts = path.split("/");
            if (parts.length == 3) {
                try {
                    Account acc = ledger.getAccount(parts[2]);
                    sendJson(ex, 200, String.format(
                        "{\"id\":\"%s\",\"owner\":\"%s\",\"currency\":\"%s\",\"balanceCents\":%d}",
                        acc.id(), acc.owner(), acc.currency(), acc.balanceCents()
                    ));
                    return;
                } catch (Exception e) {
                    sendJson(ex, 404, "{\"error\":\"" + e.getMessage() + "\"}");
                    return;
                }
            }
        }
        sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
    }

    private void handleTransfer(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        try {
            String key = extractString(body, "idempotencyKey");
            String from = extractString(body, "fromAccountId");
            String to = extractString(body, "toAccountId");
            long amount = extractLong(body, "amountCents");
            var res = ledger.transfer(key, from, to, amount);
            sendJson(ex, 200, String.format(
                "{\"transactionId\":\"%s\",\"status\":\"%s\",\"amountCents\":%d,\"idempotentReplay\":%b}",
                res.transactionId(), res.status(), res.amountCents(), res.idempotentReplay()
            ));
        } catch (Exception e) {
            sendJson(ex, 400, "{\"error\":\"" + e.getMessage() + "\"}");
        }
    }

    private static String extractString(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing field: " + field);
        return m.group(1);
    }

    private static long extractLong(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing numeric field: " + field);
        return Long.parseLong(m.group(1));
    }

    private static void sendJson(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    public void start() { server.start(); }
    public void stop() { server.stop(0); }

    public static void main(String[] args) throws IOException {
        LedgerService service = new LedgerService();
        service.createAccount("acct-alice", "Alice", "USD", 100_000);
        service.createAccount("acct-bob", "Bob", "USD", 50_000);
        LedgerHttpServer http = new LedgerHttpServer(service, 8081);
        http.start();
        System.out.println("LedgerFlow listening on http://127.0.0.1:8081");
    }
}
