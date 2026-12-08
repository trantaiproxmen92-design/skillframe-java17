package com.skillframe.service;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local zero-auth HTTP/HTTPS CONNECT proxy relay.
 * Chrome connects to 127.0.0.1:<localPort> without any auth popup,
 * while this relay injects Proxy-Authorization: Basic <user:pass> to the upstream proxy.
 */
public class LocalProxyRelay {
    private static final Map<String, Integer> activeRelays = new ConcurrentHashMap<>();
    private static final ExecutorService pool = Executors.newCachedThreadPool();

    public static int getOrStart(String upstreamHost, int upstreamPort, String user, String pass) throws IOException {
        String key = upstreamHost + ":" + upstreamPort + ":" + user + ":" + pass;
        Integer existing = activeRelays.get(key);
        if (existing != null) return existing;

        int preferredPort = 18000 + Math.abs(key.hashCode() % 1000);
        ServerSocket server;
        try {
            server = new ServerSocket(preferredPort, 50, InetAddress.getByName("127.0.0.1"));
        } catch (IOException busy) {
            server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        }
        int localPort = server.getLocalPort();
        activeRelays.put(key, localPort);

        String authHeader = (user != null && !user.isEmpty())
                ? "Proxy-Authorization: Basic " + Base64.getEncoder().encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8)) + "\r\n"
                : "";

        final ServerSocket srv = server;
        pool.submit(() -> {
            while (!srv.isClosed()) {
                try {
                    Socket client = srv.accept();
                    pool.submit(() -> handleClient(client, upstreamHost, upstreamPort, authHeader));
                } catch (IOException ignored) { break; }
            }
        });
        return localPort;
    }

    private static void handleClient(Socket client, String upHost, int upPort, String authHeader) {
        try (client; Socket upstream = new Socket()) {
            upstream.connect(new InetSocketAddress(upHost, upPort), 10000);
            InputStream cin = client.getInputStream();
            OutputStream cout = client.getOutputStream();
            InputStream uin = upstream.getInputStream();
            OutputStream uout = upstream.getOutputStream();

            // Read first request header block from Chrome
            ByteArrayOutputStream reqBuf = new ByteArrayOutputStream();
            int b, state = 0;
            while ((b = cin.read()) != -1) {
                reqBuf.write(b);
                if (state == 0 && b == '\r') state = 1;
                else if (state == 1 && b == '\n') state = 2;
                else if (state == 2 && b == '\r') state = 3;
                else if (state == 3 && b == '\n') break;
                else state = 0;
                if (reqBuf.size() > 65536) break;
            }
            if (reqBuf.size() == 0) return;

            String headers = reqBuf.toString(StandardCharsets.ISO_8859_1);
            if (!authHeader.isEmpty() && !headers.toLowerCase().contains("proxy-authorization:")) {
                int end = headers.lastIndexOf("\r\n\r\n");
                if (end > 0) {
                    headers = headers.substring(0, end + 2) + authHeader + "\r\n";
                }
            }
            uout.write(headers.getBytes(StandardCharsets.ISO_8859_1));
            uout.flush();

            // Bidirectional tunnel
            Thread t1 = new Thread(() -> pipe(cin, uout));
            t1.start();
            pipe(uin, cout);
            t1.join(2000);
        } catch (Exception ignored) {}
    }

    private static void pipe(InputStream in, OutputStream out) {
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {}
    }
}
