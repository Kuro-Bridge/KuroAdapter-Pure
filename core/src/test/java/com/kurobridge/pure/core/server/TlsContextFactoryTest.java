// TlsContextFactory 与 wss:// 启动校验单测（PKCS12 Keystore + PKCS#8 PEM + fail-fast 报错指路）
package com.kurobridge.pure.core.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kurobridge.pure.core.business.BridgeRuntime;
import com.kurobridge.pure.core.business.ConfigException;
import com.kurobridge.pure.core.business.PureConfig;
import com.kurobridge.pure.core.protocol.ProtocolVersions;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Key;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.java_websocket.protocols.Protocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TlsContextFactoryTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String HELLO_ID = "3f9d2c1e-8b4a-4c3e-9a2d-7f1e5b6c8d90";

    @Test
    void 未启用TLS返回null(@TempDir Path tempDir) {
        assertNull(TlsContextFactory.create(null, tempDir));
        assertNull(TlsContextFactory.create(PureConfig.WsTlsConfig.defaults(), tempDir));
    }

    @Test
    void keystore文件缺失或密码错误_failFast抛ConfigException(@TempDir Path tempDir) throws Exception {
        PureConfig.WsTlsConfig missing = PureConfig.WsTlsConfig.keystore("missing.p12", "changeit", null, "PKCS12");
        ConfigException missingEx =
                assertThrows(ConfigException.class, () -> TlsContextFactory.create(missing, tempDir));
        assertTrue(missingEx.getMessage().contains("missing.p12"));

        Path p12 = generateSelfSignedPkcs12(tempDir, "server.p12", "secret123");
        PureConfig.WsTlsConfig wrongPass =
                PureConfig.WsTlsConfig.keystore(p12.toString(), "wrong-pass", null, "PKCS12");
        ConfigException wrongEx =
                assertThrows(ConfigException.class, () -> TlsContextFactory.create(wrongPass, tempDir));
        assertTrue(wrongEx.getMessage().contains("加载失败"));
    }

    @Test
    void pem文件缺失或PKCS1私钥_failFast抛ConfigException指路(@TempDir Path tempDir) throws Exception {
        Path cert = tempDir.resolve("cert.pem");
        Path key = tempDir.resolve("key.pem");
        Files.writeString(cert, "dummy");

        PureConfig.WsTlsConfig missingKey = PureConfig.WsTlsConfig.pem(cert.toString(), key.toString());
        assertThrows(ConfigException.class, () -> TlsContextFactory.create(missingKey, tempDir));

        // 有效证书 + PKCS#1 私钥 → 给出转换 PKCS#8 的明确指路
        Path p12 = generateSelfSignedPkcs12(tempDir, "for-pem.p12", "secret123");
        exportCertPem(p12, "secret123", cert);
        Files.writeString(key, "-----BEGIN RSA PRIVATE KEY-----\nAAAA\n-----END RSA PRIVATE KEY-----\n");

        PureConfig.WsTlsConfig pkcs1 = PureConfig.WsTlsConfig.pem(cert.toString(), key.toString());
        ConfigException ex = assertThrows(ConfigException.class, () -> TlsContextFactory.create(pkcs1, tempDir));
        assertTrue(ex.getMessage().contains("PKCS#8"));
    }

    @Test
    void pkcs12与pem均可启动原生WSS服务并完成握手(@TempDir Path tempDir) throws Exception {
        Path p12 = generateSelfSignedPkcs12(tempDir, "server.p12", "secret123");
        SSLContext keystoreCtx = TlsContextFactory.create(
                PureConfig.WsTlsConfig.keystore("server.p12", "secret123", null, "PKCS12"), tempDir);
        assertNotNull(keystoreCtx);
        verifyWssHandshake(keystoreCtx);

        Path certPem = tempDir.resolve("fullchain.pem");
        Path keyPem = tempDir.resolve("privkey.pem");
        exportCertAndPkcs8KeyPem(p12, "secret123", certPem, keyPem);
        SSLContext pemCtx =
                TlsContextFactory.create(PureConfig.WsTlsConfig.pem("fullchain.pem", "privkey.pem"), tempDir);
        assertNotNull(pemCtx);
        verifyWssHandshake(pemCtx);
    }

    @Test
    void bridgeRuntime启用TLS但证书缺失_启动期failFast不监听(@TempDir Path tempDir) throws Exception {
        Path configFile = tempDir.resolve("config.jsonc");
        Files.writeString(
                configFile,
                """
                {
                    "channels": ["114514"],
                    "token": "dev-token",
                    "ws": {
                        "host": "127.0.0.1",
                        "port": 0,
                        "tls": {
                            "enabled": true,
                            "keystorePath": "nonexistent.p12",
                            "keystorePassword": "changeit"
                        }
                    }
                }
                """
                        .replace("\"port\": 0,", ""),
                StandardCharsets.UTF_8);

        BridgeRuntime runtime = new BridgeRuntime(tempDir, "1.0.0", new Fakes.CollectingLogger());
        ConfigException failure = assertThrows(
                ConfigException.class,
                () -> runtime.start(
                        DirectBusinessScheduler.INSTANCE,
                        msg -> {},
                        cmd -> CompletableFuture.completedFuture(CommandResultBody.success())));
        assertTrue(failure.getMessage().contains("nonexistent.p12"));
        assertEquals(-1, runtime.boundPort());
    }

    private void verifyWssHandshake(SSLContext serverSsl) throws Exception {
        SessionContext ctx = new SessionContext(
                "tls-srv",
                "1.0.0",
                "",
                () -> List.of("114514"),
                ServerTimeouts.defaults(),
                new Fakes.ManualScheduler(),
                DirectBusinessScheduler.INSTANCE,
                new Fakes.RecordingHooks(),
                new Fakes.CollectingLogger());
        PureWsServer server = new PureWsServer("127.0.0.1", 0, ctx, 1024 * 1024, 60, serverSsl);
        assertTrue(server.isTlsEnabled());
        int port = server.startAndWait();
        try {
            CompletableFuture<String> replyFuture = new CompletableFuture<>();
            WebSocketClient client =
                    new WebSocketClient(
                            URI.create("wss://127.0.0.1:" + port),
                            new Draft_6455(List.of(), List.of(new Protocol(ProtocolVersions.WS_SUBPROTOCOL)))) {
                        @Override
                        public void onOpen(ServerHandshake handshake) {}

                        @Override
                        public void onMessage(String message) {
                            replyFuture.complete(message);
                        }

                        @Override
                        public void onClose(int code, String reason, boolean remote) {}

                        @Override
                        public void onError(Exception ex) {}
                    };
            client.setSocketFactory(trustAllSslContext().getSocketFactory());
            assertTrue(client.connectBlocking(5, TimeUnit.SECONDS), "WSS 客户端应成功建立 TLS 连接");
            try {
                client.send("{\"header\":{\"type\":\"hello\",\"id\":\"" + HELLO_ID + "\"},"
                        + "\"body\":{\"peerId\":\"tls-peer\",\"platform\":\"test\",\"version\":\"1.0\","
                        + "\"protocolVersion\":\"1.0.0\"}}");
                String reply = replyFuture.get(5, TimeUnit.SECONDS);
                JsonNode node = MAPPER.readTree(reply);
                assertEquals("hello_ack", node.get("header").get("type").asText());
                assertTrue(node.get("body").get("ok").asBoolean());
                assertEquals("tls-srv", node.get("body").get("serverId").asText());
            } finally {
                client.closeBlocking();
            }
        } finally {
            server.shutdown();
        }
    }

    private static SSLContext trustAllSslContext() throws Exception {
        TrustManager[] trustAll = new TrustManager[] {
            new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {}

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {}

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, trustAll, null);
        return ctx;
    }

    private static Path generateSelfSignedPkcs12(Path dir, String filename, String password) throws Exception {
        Path p12 = dir.resolve(filename);
        String javaHome = System.getProperty("java.home");
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "keytool.exe" : "keytool";
        Path keytool = Path.of(javaHome, "bin", exe);
        Process process = new ProcessBuilder(
                        keytool.toString(),
                        "-genkeypair",
                        "-alias",
                        "server",
                        "-keyalg",
                        "RSA",
                        "-keysize",
                        "2048",
                        "-validity",
                        "1",
                        "-dname",
                        "CN=localhost",
                        "-ext",
                        "SAN=dns:localhost,ip:127.0.0.1",
                        "-storetype",
                        "PKCS12",
                        "-keystore",
                        p12.toString(),
                        "-storepass",
                        password,
                        "-keypass",
                        password)
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), "keytool 超时：" + output);
        assertEquals(0, process.exitValue(), "keytool 生成测试证书失败：" + output);
        return p12;
    }

    private static void exportCertPem(Path p12, String password, Path certPem) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(p12)) {
            ks.load(in, password.toCharArray());
        }
        Certificate cert = ks.getCertificate("server");
        String pem = "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(cert.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        Files.writeString(certPem, pem, StandardCharsets.UTF_8);
    }

    private static void exportCertAndPkcs8KeyPem(Path p12, String password, Path certPem, Path keyPem)
            throws Exception {
        exportCertPem(p12, password, certPem);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(p12)) {
            ks.load(in, password.toCharArray());
        }
        Key key = ks.getKey("server", password.toCharArray());
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(key.getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Files.writeString(keyPem, pem, StandardCharsets.UTF_8);
    }
}
