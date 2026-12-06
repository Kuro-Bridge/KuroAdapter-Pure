// 长命令输出自动分段回传与 PeerSession/OutboundFrames 往返单测
package com.kurobridge.pure.core.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.kurobridge.pure.core.protocol.Frame;
import com.kurobridge.pure.core.protocol.FrameCodec;
import com.kurobridge.pure.core.protocol.FrameValidationException;
import com.kurobridge.pure.core.protocol.Frames;
import com.kurobridge.pure.core.protocol.OutboundFrames;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class CommandOutputChunkerTest {

    private static final String HELLO_ID = "3f9d2c1e-8b4a-4c3e-9a2d-7f1e5b6c8d90";
    private static final String CMD_ID = "c0ffee00-0000-4000-8000-000000000042";

    @Test
    void 短输出与错误结果保持单帧无分段字段() {
        CommandResultBody shortOk = CommandResultBody.success(List.of("line1", "line2"));
        List<CommandResultBody> chunks = CommandOutputChunker.chunkIfNeeded(shortOk, 1500);
        assertEquals(1, chunks.size());
        assertFalse(chunks.get(0).isChunked());
        assertNull(chunks.get(0).chunkIndex());
        assertNull(chunks.get(0).isFinal());

        CommandResultBody err = CommandResultBody.failure("forbidden");
        assertEquals(List.of(err), CommandOutputChunker.chunkIfNeeded(err, 10));

        // threshold=0 关闭分段
        CommandResultBody longOk = CommandResultBody.success(List.of("a".repeat(2000)));
        List<CommandResultBody> disabled = CommandOutputChunker.chunkIfNeeded(longOk, 0);
        assertEquals(1, disabled.size());
        assertFalse(disabled.get(0).isChunked());
    }

    @Test
    void 超长多行输出按行边界自动分段并附带元信息() {
        CommandResultBody body = CommandResultBody.success(List.of("1234567890", "abcdefghij", "klmnopqrst"));
        // 阈值 15：每行 10 字符，两行拼接 21 > 15，应拆为 3 片
        List<CommandResultBody> chunks = CommandOutputChunker.chunkIfNeeded(body, 15);
        assertEquals(3, chunks.size());

        assertEquals(0, chunks.get(0).chunkIndex());
        assertEquals(3, chunks.get(0).totalChunks());
        assertEquals(Boolean.FALSE, chunks.get(0).isFinal());
        assertEquals(List.of("1234567890"), chunks.get(0).output());

        assertEquals(1, chunks.get(1).chunkIndex());
        assertEquals(3, chunks.get(1).totalChunks());
        assertEquals(Boolean.FALSE, chunks.get(1).isFinal());
        assertEquals(List.of("abcdefghij"), chunks.get(1).output());

        assertEquals(2, chunks.get(2).chunkIndex());
        assertEquals(3, chunks.get(2).totalChunks());
        assertEquals(Boolean.TRUE, chunks.get(2).isFinal());
        assertEquals(List.of("klmnopqrst"), chunks.get(2).output());
    }

    @Test
    void 超长单行按字符切分且不撕裂代理对() {
        String emojis = "😀".repeat(6); // 每个 emoji 占 2 个 UTF-16 char，总长 12
        List<CommandResultBody> chunks =
                CommandOutputChunker.chunkIfNeeded(CommandResultBody.success(List.of(emojis)), 5);
        assertEquals(3, chunks.size());
        StringBuilder reassembled = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            CommandResultBody chunk = chunks.get(i);
            assertEquals(i, chunk.chunkIndex());
            assertEquals(chunks.size(), chunk.totalChunks());
            assertEquals(i == chunks.size() - 1, chunk.isFinal());
            String piece = chunk.output().get(0);
            assertTrue(piece.length() <= 5);
            assertFalse(Character.isHighSurrogate(piece.charAt(piece.length() - 1)));
            assertFalse(Character.isLowSurrogate(piece.charAt(0)));
            reassembled.append(piece);
        }
        assertEquals(emojis, reassembled.toString());
    }

    @Test
    void peerSession发送超长命令输出时同id连续回传多分片() {
        Fakes.FakeConnection conn = new Fakes.FakeConnection();
        Fakes.RecordingHooks hooks = new Fakes.RecordingHooks();
        hooks.setCommandHandler(cmd -> CompletableFuture.completedFuture(
                CommandResultBody.success(List.of("line-1-xxxxxxxx", "line-2-yyyyyyyy", "line-3-zzzzzzzz"))));
        SessionContext ctx = new SessionContext(
                "srv-1",
                "1.0.0",
                "",
                () -> List.of("114514"),
                ServerTimeouts.defaults(),
                new Fakes.ManualScheduler(),
                DirectBusinessScheduler.INSTANCE,
                hooks,
                new Fakes.CollectingLogger(),
                20);
        PeerSession session = new PeerSession(conn, ctx);
        session.start();
        session.onMessage("{\"header\":{\"type\":\"hello\",\"id\":\"" + HELLO_ID
                + "\"},\"body\":{\"peerId\":\"p1\",\"platform\":\"qq\",\"version\":\"1.0\","
                + "\"protocolVersion\":\"1.0.0\",\"capabilities\":[\"command_streaming\"]}}");
        conn.clearSent();

        session.onMessage("{\"header\":{\"type\":\"command\",\"id\":\"" + CMD_ID
                + "\"},\"body\":{\"command\":\"help\",\"source\":{\"channel\":\"114514\",\"userId\":\"10001\"}}}");

        assertEquals(3, conn.sent().size(), "超阈值输出应拆为 3 帧 command_result");
        for (int i = 0; i < 3; i++) {
            Frame parsed = FrameCodec.parseWire(conn.sent().get(i));
            assertEquals("command_result", parsed.type());
            assertEquals(CMD_ID, parsed.id());
            CommandResultBody decoded = OutboundFrames.commandResult(parsed);
            assertTrue(decoded.ok());
            assertEquals(i, decoded.chunkIndex());
            assertEquals(3, decoded.totalChunks());
            assertEquals(i == 2, decoded.isFinal());
        }
    }

    @Test
    void outboundFrames拒绝非法分段元数据() {
        Frame missingIsFinal = FrameCodec.parseWire("{\"header\":{\"type\":\"command_result\",\"id\":\"" + CMD_ID
                + "\"},\"body\":{\"ok\":true,\"output\":[\"a\"],\"chunkIndex\":0}}");
        assertThrows(FrameValidationException.class, () -> OutboundFrames.commandResult(missingIsFinal));

        Frame indexOutOfRange = FrameCodec.parseWire("{\"header\":{\"type\":\"command_result\",\"id\":\"" + CMD_ID
                + "\"},\"body\":{\"ok\":true,\"output\":[\"a\"],\"chunkIndex\":2,\"totalChunks\":2,\"isFinal\":true}}");
        assertThrows(FrameValidationException.class, () -> OutboundFrames.commandResult(indexOutOfRange));

        // 单帧编码不含 chunkIndex/totalChunks/isFinal
        Frame single = Frames.commandResult(CMD_ID, CommandResultBody.success(List.of("ok")));
        JsonNode body = single.body();
        assertNull(body.get("chunkIndex"));
        assertNull(body.get("totalChunks"));
        assertNull(body.get("isFinal"));
    }
}
