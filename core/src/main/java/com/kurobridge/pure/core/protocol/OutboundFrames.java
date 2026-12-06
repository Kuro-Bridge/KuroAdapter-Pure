// 出帧集（Server→Peer）的具体帧型校验（两段式第二段）——金样本门禁 / 回帧自检用
package com.kurobridge.pure.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.kurobridge.pure.core.protocol.message.AdvancementBody;
import com.kurobridge.pure.core.protocol.message.BanBody;
import com.kurobridge.pure.core.protocol.message.BindingsUpdatedBody;
import com.kurobridge.pure.core.protocol.message.BroadcastBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.DeathBody;
import com.kurobridge.pure.core.protocol.message.GameChatBody;
import com.kurobridge.pure.core.protocol.message.HelloAckBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.KickBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.QueryResultBody;
import com.kurobridge.pure.core.protocol.message.ServerLifecycleBody;
import com.kurobridge.pure.core.protocol.message.ServerSwitchBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 出帧集校验（协议端视角的收帧集）。协议出帧在服务端侧主要由 Frames 工厂构建（类型安全），
 * 本类用于：金样本夹具按 dir=server->peer 消费、以及未来回环/录制回放的自检。
 */
public final class OutboundFrames {

    /** 出帧已知 type 清单。 */
    public static final Set<String> KNOWN_TYPES = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "hello_ack",
            "pong",
            "chat",
            "join",
            "leave",
            "death",
            "advancement",
            "kick",
            "ban",
            "broadcast",
            "server_switch",
            "status",
            "server_start",
            "server_stop",
            "bindings_updated",
            "command_result",
            "query_result")));

    private static final Set<String> ADVANCEMENT_FRAME_TYPES =
            Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList("task", "goal", "challenge")));

    private static final Set<String> BROADCAST_LEVELS =
            Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList("info", "warn", "error")));

    private OutboundFrames() {}

    /** 按已知 type 分发解析（金样本门禁用）；未知 type 抛 FrameValidationException。 */
    public static void validate(Frame frame) {
        switch (frame.type()) {
            case "hello_ack":
                helloAck(frame);
                break;
            case "pong":
                pong(frame);
                break;
            case "chat":
                gameChat(frame);
                break;
            case "join":
                join(frame);
                break;
            case "leave":
                leave(frame);
                break;
            case "death":
                death(frame);
                break;
            case "advancement":
                advancement(frame);
                break;
            case "kick":
                kick(frame);
                break;
            case "ban":
                ban(frame);
                break;
            case "broadcast":
                broadcast(frame);
                break;
            case "server_switch":
                serverSwitch(frame);
                break;
            case "status":
                status(frame);
                break;
            case "server_start":
                serverStart(frame);
                break;
            case "server_stop":
                serverStop(frame);
                break;
            case "bindings_updated":
                bindingsUpdated(frame);
                break;
            case "command_result":
                commandResult(frame);
                break;
            case "query_result":
                queryResult(frame);
                break;
            default:
                throw new FrameValidationException(String.format("未知出帧 type：%s", frame.type()));
        }
    }

    public static HelloAckBody helloAck(Frame frame) {
        requireType(frame, "hello_ack");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        boolean ok = JsonValidations.requireBooleanFlag(body, "ok");
        if (!ok) {
            return new HelloAckBody.Error(
                    JsonValidations.requireNonEmptyString(body, "error"),
                    JsonValidations.optionalErrorCode(body, "code"));
        }
        return new HelloAckBody.Ok(
                JsonValidations.requireNonEmptyString(body, "serverId"),
                JsonValidations.requireNonEmptyString(body, "version"),
                JsonValidations.requireSemver(body, "protocolVersion"),
                JsonValidations.requireNonEmptyStringArray(body, "channelBindings"),
                JsonValidations.optionalCapabilities(body, "capabilities"));
    }

    public static long pong(Frame frame) {
        requireType(frame, "pong");
        frame.requireRequestId();
        return JsonValidations.requireNonNegativeLong(JsonValidations.requireObject(frame.body()), "timestamp");
    }

    public static GameChatBody gameChat(Frame frame) {
        requireType(frame, "chat");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new GameChatBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireNonEmptyString(body, "content"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static JoinBody join(Frame frame) {
        requireType(frame, "join");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new JoinBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static LeaveBody leave(Frame frame) {
        requireType(frame, "leave");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new LeaveBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static DeathBody death(Frame frame) {
        requireType(frame, "death");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new DeathBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireString(body, "message"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static AdvancementBody advancement(Frame frame) {
        requireType(frame, "advancement");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        String frameType = JsonValidations.optionalNonEmptyString(body, "frameType");
        if (frameType != null && !ADVANCEMENT_FRAME_TYPES.contains(frameType)) {
            throw new FrameValidationException("frameType 必须是 task / goal / challenge");
        }
        return new AdvancementBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireNonEmptyString(body, "advancementKey"),
                JsonValidations.requireNonEmptyString(body, "title"),
                frameType,
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static KickBody kick(Frame frame) {
        requireType(frame, "kick");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new KickBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireString(body, "reason"),
                JsonValidations.optionalNonEmptyString(body, "operator"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static BanBody ban(Frame frame) {
        requireType(frame, "ban");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new BanBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireString(body, "reason"),
                JsonValidations.optionalNonEmptyString(body, "operator"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static BroadcastBody broadcast(Frame frame) {
        requireType(frame, "broadcast");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        String level = JsonValidations.optionalNonEmptyString(body, "level");
        if (level != null && !BROADCAST_LEVELS.contains(level)) {
            throw new FrameValidationException("level 必须是 info / warn / error");
        }
        return new BroadcastBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "content"),
                JsonValidations.optionalNonEmptyString(body, "source"),
                level,
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static ServerSwitchBody serverSwitch(Frame frame) {
        requireType(frame, "server_switch");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new ServerSwitchBody(
                JsonValidations.requireNonEmptyString(body, "channel"),
                JsonValidations.requireNonEmptyString(body, "playerName"),
                JsonValidations.optionalPlayerUuid(body, "playerUuid"),
                JsonValidations.requireNonEmptyString(body, "fromServer"),
                JsonValidations.requireNonEmptyString(body, "toServer"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static StatusBody status(Frame frame) {
        requireType(frame, "status");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new StatusBody(
                JsonValidations.requireNonNegativeDouble(body, "tps"),
                JsonValidations.requireNonNegativeLong(body, "onlinePlayers"),
                JsonValidations.requireNonNegativeLong(body, "uptimeSeconds"),
                JsonValidations.optionalNonEmptyStringArray(body, "players"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static ServerLifecycleBody serverStart(Frame frame) {
        requireType(frame, "server_start");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new ServerLifecycleBody(
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static ServerLifecycleBody serverStop(Frame frame) {
        requireType(frame, "server_stop");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new ServerLifecycleBody(
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static BindingsUpdatedBody bindingsUpdated(Frame frame) {
        requireType(frame, "bindings_updated");
        frame.requireEventHeader();
        JsonNode body = JsonValidations.requireObject(frame.body());
        return new BindingsUpdatedBody(
                JsonValidations.requireNonEmptyStringArray(body, "channelBindings"),
                JsonValidations.optionalNonEmptyString(body, "serverId"),
                JsonValidations.optionalNonEmptyString(body, "serverName"),
                JsonValidations.optionalNonNegativeLong(body, "timestamp"));
    }

    public static CommandResultBody commandResult(Frame frame) {
        requireType(frame, "command_result");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        boolean ok = JsonValidations.requireBooleanFlag(body, "ok");
        if (!ok) {
            return CommandResultBody.failure(
                    JsonValidations.requireNonEmptyString(body, "error"),
                    JsonValidations.optionalErrorCode(body, "code"));
        }
        java.util.List<String> output = JsonValidations.optionalStringArray(body, "output");
        Long chunkIndexLong = JsonValidations.optionalNonNegativeLong(body, "chunkIndex");
        Long totalChunksLong = JsonValidations.optionalNonNegativeLong(body, "totalChunks");
        Boolean isFinal = optionalBoolean(body, "isFinal");
        boolean hasAnyChunkField = chunkIndexLong != null || totalChunksLong != null || isFinal != null;
        if (!hasAnyChunkField) {
            return CommandResultBody.success(output);
        }
        if (chunkIndexLong == null || isFinal == null) {
            throw new FrameValidationException("分段 command_result 必须同时提供 chunkIndex 与 isFinal");
        }
        if (chunkIndexLong > Integer.MAX_VALUE) {
            throw new FrameValidationException("chunkIndex 超出整数范围");
        }
        Integer totalChunks = null;
        if (totalChunksLong != null) {
            if (totalChunksLong < 1 || totalChunksLong > Integer.MAX_VALUE) {
                throw new FrameValidationException("totalChunks 必须是 >= 1 的整数");
            }
            if (chunkIndexLong >= totalChunksLong) {
                throw new FrameValidationException("chunkIndex 必须小于 totalChunks");
            }
            if (isFinal != (chunkIndexLong == totalChunksLong - 1)) {
                throw new FrameValidationException("isFinal 必须与 chunkIndex === totalChunks - 1 一致");
            }
            totalChunks = totalChunksLong.intValue();
        }
        return CommandResultBody.successChunk(output, chunkIndexLong.intValue(), totalChunks, isFinal);
    }

    private static Boolean optionalBoolean(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isBoolean()) {
            throw new FrameValidationException(field + " 必须是布尔值");
        }
        return node.asBoolean();
    }

    public static QueryResultBody queryResult(Frame frame) {
        requireType(frame, "query_result");
        frame.requireRequestId();
        JsonNode body = JsonValidations.requireObject(frame.body());
        boolean ok = JsonValidations.requireBooleanFlag(body, "ok");
        if (!ok) {
            return QueryResultBody.failure(
                    JsonValidations.requireNonEmptyString(body, "error"),
                    JsonValidations.optionalErrorCode(body, "code"));
        }
        String kind = JsonValidations.requireNonEmptyString(body, "kind");
        switch (kind) {
            case "status": {
                JsonNode data = JsonValidations.requireObjectField(body, "data");
                JsonValidations.requireNonNegativeDouble(data, "tps");
                JsonValidations.requireNonNegativeLong(data, "onlinePlayers");
                JsonValidations.requireNonNegativeLong(data, "uptimeSeconds");
                JsonValidations.optionalNonEmptyStringArray(data, "players");
                return QueryResultBody.success(kind, data);
            }
            case "bindings":
            case "players":
                JsonValidations.requireNonEmptyStringArray(body, "data");
                return QueryResultBody.success(kind, body.get("data"));
            default:
                throw new FrameValidationException("query_result.kind 必须是 status、bindings 或 players：" + kind);
        }
    }

    private static void requireType(Frame frame, String expected) {
        if (!expected.equals(frame.type())) {
            throw new FrameValidationException(String.format("期望帧 %s，实际 %s", expected, frame.type()));
        }
    }
}
