// ConfigLoader：配置解析矩阵（对齐主仓 config.test.ts，剔除 runtime/embedded 段后）
package com.kurobridge.pure.core.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigLoaderTest {

    @Test
    void 合法配置通过并去重保序() {
        PureConfig config = ConfigLoader.parse("{\"channels\":[\"10001\",\"10002\",\"10001\"],\"admins\":["
                + "{\"channel\":\"10001\",\"users\":[\"alice\",\"bob\",\"alice\"]},"
                + "{\"channel\":\"10002\",\"users\":[\"carol\"]},"
                + "{\"channel\":\"10001\",\"users\":[\"dave\"]}]}");
        assertEquals(List.of("10001", "10002"), config.channels());
        assertEquals("", config.token());
        assertEquals(2, config.admins().size());
        assertEquals("10001", config.admins().get(0).channel());
        assertEquals(List.of("alice", "bob"), config.admins().get(0).users());
        assertEquals(List.of("carol"), config.admins().get(1).users());
        assertNull(config.ws());
    }

    @Test
    void token与admins缺省补齐_向后兼容旧配置() {
        PureConfig config = ConfigLoader.parse("{\"channels\":[\"10001\"]}");
        assertEquals(List.of("10001"), config.channels());
        assertEquals("", config.token());
        assertEquals(List.of(), config.admins());
        assertNull(config.ws());

        PureConfig withToken = ConfigLoader.parse("{\"channels\":[],\"token\":\"s3cret\"}");
        assertEquals("s3cret", withToken.token());
    }

    @Test
    void channels缺失_非数组_含空串_根非对象_均抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":\"10001\"}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[\"\"]}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("null"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("\"nope\""));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("[\"10001\"]"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("not-json"));
    }

    @Test
    void token非字符串_admins形状非法_抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"token\":123}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"admins\":\"alice\"}"));
        assertThrows(
                ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"admins\":[{\"channel\":\"\"}]}"));
        assertThrows(
                ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"admins\":[{\"channel\":\"c\"}]}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"admins\":[{\"channel\":\"c\",\"users\":[\"\"]}]}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"admins\":[{\"channel\":\"c\",\"users\":\"alice\"}]}"));
    }

    @Test
    void 多余字段剥离_服主加注释性字段不炸() {
        PureConfig config = ConfigLoader.parse("{\"channels\":[\"10001\"],\"extra\":1,\"token\":\"t\"}");
        assertEquals(List.of("10001"), config.channels());
        assertEquals("t", config.token());
    }

    @Test
    void ws段_整段缺省_完整_只配host_只配port() {
        assertNull(ConfigLoader.parse("{\"channels\":[]}").ws());

        PureConfig.WsListen full = ConfigLoader.parse(
                        "{\"channels\":[],\"ws\":{\"host\":\"127.0.0.1\",\"port\":25580}}")
                .ws();
        assertEquals("127.0.0.1", full.host());
        assertEquals(25580, full.port());

        PureConfig.WsListen hostOnly = ConfigLoader.parse("{\"channels\":[],\"ws\":{\"host\":\"127.0.0.1\"}}")
                .ws();
        assertEquals("127.0.0.1", hostOnly.host());
        assertNull(hostOnly.port());

        PureConfig.WsListen portOnly =
                ConfigLoader.parse("{\"channels\":[],\"ws\":{\"port\":25580}}").ws();
        assertNull(portOnly.host());
        assertEquals(25580, portOnly.port());
    }

    @Test
    void ws段非法值_抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"port\":0}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"port\":65536}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"port\":25580.5}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"port\":\"25580\"}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"host\":\"\"}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":\"25580\"}"));
    }

    @Test
    void 默认配置_空绑定_不鉴权_无管理员_无ws段() {
        PureConfig config = PureConfig.defaults();
        assertEquals(List.of(), config.channels());
        assertEquals("", config.token());
        assertEquals(List.of(), config.admins());
        assertNull(config.ws());
        assertEquals(PureConfig.DEFAULT_SERVER_ID, config.serverId());
    }

    // ---- server 段（可选根字段 server.id；进程固定，改后须重启）----

    @Test
    void serverId_缺省兜底默认_合法值保留() {
        // 无 server 字段 / server 空对象 / id 显式 null → 一律兜底默认（主仓 ADR-034 形状）
        assertEquals(
                PureConfig.DEFAULT_SERVER_ID,
                ConfigLoader.parse("{\"channels\":[]}").serverId());
        assertEquals(
                PureConfig.DEFAULT_SERVER_ID,
                ConfigLoader.parse("{\"channels\":[],\"server\":{}}").serverId());
        assertEquals(
                PureConfig.DEFAULT_SERVER_ID,
                ConfigLoader.parse("{\"channels\":[],\"server\":{\"id\":null}}").serverId());
        assertEquals(
                "my-server",
                ConfigLoader.parse("{\"channels\":[],\"server\":{\"id\":\"my-server\"}}")
                        .serverId());
    }

    @Test
    void serverId_空串_非字符串_server非对象_抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"server\":{\"id\":\"\"}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"server\":{\"id\":123}}"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"server\":\"kurobridge\"}"));
    }

    @Test
    void JSONC_行注释_块注释_行尾逗号均可解析() {
        String jsonc = "// 顶部引导注释\n"
                + "{\n"
                + "    /* 块注释：channels 是绑定频道 */\n"
                + "    \"channels\": [\n"
                + "        \"10001\", // 行尾注释\n"
                + "        \"10002\",\n"
                + "    ],\n"
                + "    \"token\": \"s3cret\", // 对端须同配\n"
                + "}\n";
        PureConfig config = ConfigLoader.parse(jsonc);
        assertEquals(List.of("10001", "10002"), config.channels());
        assertEquals("s3cret", config.token());
    }

    @Test
    void JSONC_注释未闭合_非法JSON_仍抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[] /* 未闭合"));
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[,]}"));
    }

    @Test
    void 从文件加载_读写失败抛ConfigException(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("config.jsonc");
        Files.writeString(file, "// 服主注释\n{\"channels\":[\"10001\"],\"token\":\"s3cret\"}");
        PureConfig config = ConfigLoader.load(file);
        assertEquals(List.of("10001"), config.channels());
        assertEquals("s3cret", config.token());

        assertTrue(Files.exists(file));
        assertThrows(ConfigException.class, () -> ConfigLoader.load(tempDir.resolve("missing.json")));
    }

    @Test
    void forward与status段_完整解析与缺省值() {
        PureConfig defaults = ConfigLoader.parse("{\"channels\":[]}");
        assertTrue(defaults.forward().gameToPlatform());
        assertTrue(defaults.forward().platformToGame());
        assertTrue(defaults.forward().isEventEnabled("server_start"));
        assertTrue(defaults.forward().keywords().isEmpty());
        assertTrue(defaults.forward().regexes().isEmpty());
        assertEquals(60, defaults.status().intervalSeconds());
        assertTrue(defaults.status().liveQuery());

        PureConfig custom = ConfigLoader.parse("{"
                + "\"channels\":[\"10001\"],"
                + "\"forward\":{"
                + "  \"gameToPlatform\":true,"
                + "  \"platformToGame\":false,"
                + "  \"events\":{\"death\":false,\"server_stop\":false},"
                + "  \"filter\":{\"keywords\":[\"bad\",\"bad\"],\"regexes\":[\"^foo\",\"^foo\"]}"
                + "},"
                + "\"status\":{\"intervalSeconds\":0,\"liveQuery\":false}"
                + "}");
        assertTrue(custom.forward().gameToPlatform());
        assertEquals(false, custom.forward().platformToGame());
        assertEquals(false, custom.forward().isEventEnabled("death"));
        assertEquals(false, custom.forward().isEventEnabled("server_stop"));
        assertTrue(custom.forward().isEventEnabled("chat"));
        assertEquals(List.of("bad"), custom.forward().keywords());
        assertEquals(List.of("^foo"), custom.forward().regexes());
        assertEquals(0, custom.status().intervalSeconds());
        assertEquals(false, custom.status().liveQuery());
    }

    @Test
    void forward与status非法值_抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"forward\":\"bad\"}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"forward\":{\"gameToPlatform\":\"yes\"}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"forward\":{\"events\":{\"chat\":1}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"forward\":{\"filter\":{\"regexes\":[\"[unclosed\"]}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"status\":{\"intervalSeconds\":-1}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"status\":{\"intervalSeconds\":1.5}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"status\":{\"liveQuery\":\"yes\"}}"));
    }

    @Test
    void display与commands与whitelist段_完整解析与缺省值() {
        PureConfig defaults = ConfigLoader.parse("{\"channels\":[]}");
        assertEquals("", defaults.display().prefix());
        assertEquals(
                PureConfig.DisplayConfig.DEFAULT_PLATFORM_CHAT_FORMAT,
                defaults.display().platformChatFormat());
        assertTrue(defaults.display().translateColorCodes());
        assertTrue(defaults.commands().publicAllowed().isEmpty());
        assertTrue(defaults.commands().denied().isEmpty());
        assertTrue(defaults.commands().groups().isEmpty());
        assertEquals(false, defaults.whitelist().selfService());
        assertEquals(false, defaults.whitelist().requireApproval());
        assertEquals(1, defaults.whitelist().maxBindingsPerUser());

        PureConfig custom = ConfigLoader.parse("{"
                + "\"channels\":[\"100\"],"
                + "\"admins\":[{\"channel\":\"100\",\"users\":[\"u1\"],\"allowedCommands\":[\"whitelist *\"],\"deniedCommands\":[\"stop\"]}],"
                + "\"display\":{\"prefix\":\"&6[QQ] \",\"platformChatFormat\":\"{prefix}[{channel}] {sender}: {content}\",\"translateColorCodes\":false},"
                + "\"commands\":{"
                + "  \"publicAllowed\":[\"list\",\"tps\"],"
                + "  \"denied\":[\"op\"],"
                + "  \"groups\":[{\"name\":\"mod\",\"channels\":[\"100\"],\"users\":[\"u2\"],\"allowedCommands\":[\"kick\"],\"deniedCommands\":[\"ban\"]}]"
                + "},"
                + "\"whitelist\":{\"selfService\":true,\"requireApproval\":true,\"maxBindingsPerUser\":2,\"usernameRegex\":\"^[A-Za-z0-9_]{3,20}$\"}"
                + "}");
        assertEquals(List.of("whitelist *"), custom.admins().get(0).allowedCommands());
        assertEquals(List.of("stop"), custom.admins().get(0).deniedCommands());
        assertEquals("&6[QQ] ", custom.display().prefix());
        assertEquals("{prefix}[{channel}] {sender}: {content}", custom.display().platformChatFormat());
        assertEquals(false, custom.display().translateColorCodes());
        assertEquals(List.of("list", "tps"), custom.commands().publicAllowed());
        assertEquals(List.of("op"), custom.commands().denied());
        assertEquals(1, custom.commands().groups().size());
        assertEquals("mod", custom.commands().groups().get(0).name());
        assertTrue(custom.whitelist().selfService());
        assertTrue(custom.whitelist().requireApproval());
        assertEquals(2, custom.whitelist().maxBindingsPerUser());
        assertEquals("^[A-Za-z0-9_]{3,20}$", custom.whitelist().usernameRegex());
    }

    @Test
    void display与commands与whitelist非法值_抛ConfigException() {
        assertThrows(ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"display\":\"bad\"}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"display\":{\"platformChatFormat\":\"\"}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"commands\":{\"publicAllowed\":[\"regex:[unclosed\"]}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"commands\":{\"denied\":[\"regex:\"]}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"commands\":{\"groups\":[{\"name\":\"\"}]}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"whitelist\":{\"maxBindingsPerUser\":-1}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"whitelist\":{\"usernameRegex\":\"[unclosed\"}}"));
    }

    @Test
    void ws安全边界与TLS配置解析与校验() {
        PureConfig.WsListen defaults = ConfigLoader.parse("{\"channels\":[],\"ws\":{\"host\":\"127.0.0.1\"}}")
                .ws();
        assertEquals(PureConfig.WsListen.DEFAULT_MAX_FRAME_SIZE, defaults.maxFrameSize());
        assertEquals(
                PureConfig.WsListen.DEFAULT_CONNECTION_LOST_TIMEOUT_SECONDS, defaults.connectionLostTimeoutSeconds());
        assertEquals(PureConfig.WsListen.DEFAULT_COMMAND_CHUNK_THRESHOLD, defaults.commandChunkThreshold());
        assertEquals(false, defaults.tls().enabled());

        PureConfig.WsListen keystoreWs = ConfigLoader.parse("{\"channels\":[],\"ws\":{"
                        + "\"maxFrameSize\":262144,\"connectionLostTimeoutSeconds\":30,\"commandChunkThreshold\":2000,"
                        + "\"tls\":{\"enabled\":true,\"keystorePath\":\"certs/s.p12\",\"keystorePassword\":\"p1\",\"keyPassword\":\"p2\",\"keystoreType\":\"JKS\"}"
                        + "}}")
                .ws();
        assertEquals(262144, keystoreWs.maxFrameSize());
        assertEquals(30, keystoreWs.connectionLostTimeoutSeconds());
        assertEquals(2000, keystoreWs.commandChunkThreshold());
        assertTrue(keystoreWs.tls().enabled());
        assertEquals("certs/s.p12", keystoreWs.tls().keystorePath());
        assertEquals("p1", keystoreWs.tls().keystorePassword());
        assertEquals("p2", keystoreWs.tls().keyPassword());
        assertEquals("JKS", keystoreWs.tls().keystoreType());
        assertEquals(false, keystoreWs.tls().isPemMode());

        PureConfig.WsListen pemWs = ConfigLoader.parse("{\"channels\":[],\"ws\":{"
                        + "\"connectionLostTimeoutSeconds\":0,\"commandChunkThreshold\":0,"
                        + "\"tls\":{\"enabled\":true,\"certPath\":\"fullchain.pem\",\"keyPath\":\"privkey.pem\"}"
                        + "}}")
                .ws();
        assertEquals(0, pemWs.connectionLostTimeoutSeconds());
        assertEquals(0, pemWs.commandChunkThreshold());
        assertTrue(pemWs.tls().enabled());
        assertTrue(pemWs.tls().isPemMode());
        assertEquals("fullchain.pem", pemWs.tls().certPath());
        assertEquals("privkey.pem", pemWs.tls().keyPath());

        // 非法值：帧上限过小、负数超时/阈值、TLS 缺字段或双模式冲突
        assertThrows(
                ConfigException.class, () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"maxFrameSize\":512}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"connectionLostTimeoutSeconds\":-1}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"commandChunkThreshold\":-5}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse("{\"channels\":[],\"ws\":{\"tls\":{\"enabled\":true}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse(
                        "{\"channels\":[],\"ws\":{\"tls\":{\"enabled\":true,\"keystorePath\":\"a.p12\"}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse(
                        "{\"channels\":[],\"ws\":{\"tls\":{\"enabled\":true,\"certPath\":\"c.pem\"}}}"));
        assertThrows(
                ConfigException.class,
                () -> ConfigLoader.parse(
                        "{\"channels\":[],\"ws\":{\"tls\":{"
                                + "\"enabled\":true,\"keystorePath\":\"a.p12\",\"keystorePassword\":\"p\",\"certPath\":\"c.pem\",\"keyPath\":\"k.pem\"}}}"));
    }
}
