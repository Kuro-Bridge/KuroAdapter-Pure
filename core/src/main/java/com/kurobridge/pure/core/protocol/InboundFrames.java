// 收帧集（Peer→Server）的具体帧型校验（两段式第二段）——已知 type 的分界清单 + 逐帧解析
package com.kurobridge.pure.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandSource;
import com.kurobridge.pure.core.protocol.message.HelloBody;
import com.kurobridge.pure.core.protocol.message.PlatformChatBody;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 已知收帧 type = hello / ping / chat / command / query（对齐 KuroProtocol WS_INBOUND_TYPES）。
 * 每个解析方法做完整第二段校验（请求帧 id 必填 / 事件帧严格 header + body 字段约束），
 * 失败抛 FrameValidationException。
 */
public final class InboundFrames {

    /** 服务端已知收帧 type 清单（两段式解析的「已知/未知」分界）。 */
    public static final Set<String> KNOWN_TYPES = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList("hello", "ping", "chat", "command", "query")));

    private InboundFrames() {}

    /** 按已知 type 分发解析（金样本门禁用）；未知 type 抛 FrameValidationException。 */
    public static void validate(Frame frame) {
        switch (frame.type()) {
            case "hello":
                hello(frame);
                break;
            case "ping":
                ping(frame);
                break;
            case "chat":
                platformChat(frame);
                break;
            case "command":
                command(frame);
                break;
            case "query":
                query(frame);
                break;
            default:
                throw new FrameValidationException(String.format("未知收帧 type：%s", frame.type()));
        }
    }

    public static HelloBody hello(Frame frame) {
        requireType(frame, "hello");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new HelloBody(
                JsonValidations.requireNonEmptyString(body, "peerId"),
                JsonValidations.requireNonEmptyString(body, "platform"),
                JsonValidations.requireNonEmptyString(body, "version"),
                JsonValidations.requireSemver(body, "protocolVersion"),
                JsonValidations.optionalNonEmptyString(body, "token"),
                JsonValidations.optionalNonEmptyString(body, "client"),
                JsonValidations.optionalCapabilities(body, "capabilities"));
    }

    public static long ping(Frame frame) {
        requireType(frame, "ping");
        frame.requireRequestId();
        return JsonValidations.requireNonNegativeLong(JsonValidations.requireObject(frame.body()), "timestamp");
    }

    public static PlatformChatBody platformChat(Frame frame) {
        requireType(frame, "chat");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new PlatformChatBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "sender"),
                JsonValidations.requireNonEmptyString(body, "content"));
    }

    public static CommandBody command(Frame frame) {
        requireType(frame, "command");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        // 只做 min(1) 非空校验（对齐 zod SSOT）——「不含前导斜杠」是对端调用约定（peer-guide
        // 文档说明），协议层不拒绝，跨实现行为一致
        String command = JsonValidations.requireNonEmptyString(body, "command");
        JsonNode source = JsonValidations.requireObjectField(body, "source");
        return new CommandBody(
                command,
                new CommandSource(
                        JsonValidations.requireNonEmptyString(source, "channel"),
                        JsonValidations.requireNonEmptyString(source, "userId")));
    }

    public static String query(Frame frame) {
        requireType(frame, "query");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        String kind = JsonValidations.requireNonEmptyString(body, "kind");
        if (!"status".equals(kind) && !"bindings".equals(kind) && !"players".equals(kind)) {
            throw new FrameValidationException(String.format("query.kind 必须是 status、bindings 或 players：%s", kind));
        }
        return kind;
    }

    private static void requireType(Frame frame, String expected) {
        if (!expected.equals(frame.type())) {
            throw new FrameValidationException(String.format("期望帧 %s，实际 %s", expected, frame.type()));
        }
    }
}
