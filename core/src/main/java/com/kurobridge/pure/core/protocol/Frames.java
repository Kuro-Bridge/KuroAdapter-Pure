// 出帧工厂：Server→Peer 全部帧型 + 未知帧回执（body 用 Jackson 显式构建，不依赖反射）
package com.kurobridge.pure.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kurobridge.pure.core.protocol.message.AdvancementBody;
import com.kurobridge.pure.core.protocol.message.BanBody;
import com.kurobridge.pure.core.protocol.message.BindingsUpdatedBody;
import com.kurobridge.pure.core.protocol.message.BroadcastBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.protocol.message.DeathBody;
import com.kurobridge.pure.core.protocol.message.GameChatBody;
import com.kurobridge.pure.core.protocol.message.JoinBody;
import com.kurobridge.pure.core.protocol.message.KickBody;
import com.kurobridge.pure.core.protocol.message.LeaveBody;
import com.kurobridge.pure.core.protocol.message.QueryResultBody;
import com.kurobridge.pure.core.protocol.message.ServerLifecycleBody;
import com.kurobridge.pure.core.protocol.message.ServerSwitchBody;
import com.kurobridge.pure.core.protocol.message.StatusBody;
import java.util.List;

/** 出帧构建（构造 Frame；线文本经 FrameCodec.encode 落地）。 */
public final class Frames {

    /** 未知帧容忍的回执错误文案（协议契约固定值）。 */
    public static final String UNKNOWN_FRAME_TYPE = "unknown frame type";

    private Frames() {}

    public static Frame helloAckOk(String id, String serverId, String serverVersion, List<String> channelBindings) {
        return helloAckOk(id, serverId, serverVersion, channelBindings, null);
    }

    public static Frame helloAckOk(
            String id, String serverId, String serverVersion, List<String> channelBindings, List<String> capabilities) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", true);
        body.put("serverId", serverId);
        body.put("version", serverVersion);
        body.put("protocolVersion", ProtocolVersions.PROTOCOL_VERSION);
        body.set("channelBindings", stringArray(channelBindings));
        if (capabilities != null && !capabilities.isEmpty()) {
            body.set("capabilities", stringArray(capabilities));
        }
        return new Frame("hello_ack", id, header("hello_ack", id), body);
    }

    public static Frame helloAckError(String id, String error) {
        return helloAckError(id, error, null);
    }

    public static Frame helloAckError(String id, String error, String code) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", false);
        body.put("error", error);
        if (code != null && !code.isEmpty()) {
            body.put("code", code);
        }
        return new Frame("hello_ack", id, header("hello_ack", id), body);
    }

    public static Frame pong(String id, long timestamp) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("timestamp", timestamp);
        return new Frame("pong", id, header("pong", id), body);
    }

    public static Frame gameChat(GameChatBody chat) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", chat.channel());
        body.put("playerName", chat.playerName());
        putOptionalString(body, "playerUuid", chat.playerUuid());
        body.put("content", chat.content());
        putEventEnvelope(body, chat.serverId(), chat.serverName(), chat.timestamp());
        return event("chat", body);
    }

    public static Frame join(JoinBody join) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", join.channel());
        body.put("playerName", join.playerName());
        putOptionalString(body, "playerUuid", join.playerUuid());
        putEventEnvelope(body, join.serverId(), join.serverName(), join.timestamp());
        return event("join", body);
    }

    public static Frame leave(LeaveBody leave) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", leave.channel());
        body.put("playerName", leave.playerName());
        putOptionalString(body, "playerUuid", leave.playerUuid());
        putEventEnvelope(body, leave.serverId(), leave.serverName(), leave.timestamp());
        return event("leave", body);
    }

    public static Frame death(DeathBody death) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", death.channel());
        body.put("playerName", death.playerName());
        putOptionalString(body, "playerUuid", death.playerUuid());
        body.put("message", death.message());
        putEventEnvelope(body, death.serverId(), death.serverName(), death.timestamp());
        return event("death", body);
    }

    public static Frame advancement(AdvancementBody advancement) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", advancement.channel());
        body.put("playerName", advancement.playerName());
        putOptionalString(body, "playerUuid", advancement.playerUuid());
        body.put("advancementKey", advancement.advancementKey());
        body.put("title", advancement.title());
        putOptionalString(body, "frameType", advancement.frameType());
        putEventEnvelope(body, advancement.serverId(), advancement.serverName(), advancement.timestamp());
        return event("advancement", body);
    }

    public static Frame kick(KickBody kick) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", kick.channel());
        body.put("playerName", kick.playerName());
        putOptionalString(body, "playerUuid", kick.playerUuid());
        body.put("reason", kick.reason());
        putOptionalString(body, "operator", kick.operator());
        putEventEnvelope(body, kick.serverId(), kick.serverName(), kick.timestamp());
        return event("kick", body);
    }

    public static Frame ban(BanBody ban) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", ban.channel());
        body.put("playerName", ban.playerName());
        putOptionalString(body, "playerUuid", ban.playerUuid());
        body.put("reason", ban.reason());
        putOptionalString(body, "operator", ban.operator());
        putEventEnvelope(body, ban.serverId(), ban.serverName(), ban.timestamp());
        return event("ban", body);
    }

    public static Frame broadcast(BroadcastBody broadcast) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", broadcast.channel());
        body.put("content", broadcast.content());
        putOptionalString(body, "source", broadcast.source());
        putOptionalString(body, "level", broadcast.level());
        putEventEnvelope(body, broadcast.serverId(), broadcast.serverName(), broadcast.timestamp());
        return event("broadcast", body);
    }

    public static Frame serverSwitch(ServerSwitchBody serverSwitch) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("channel", serverSwitch.channel());
        body.put("playerName", serverSwitch.playerName());
        putOptionalString(body, "playerUuid", serverSwitch.playerUuid());
        body.put("fromServer", serverSwitch.fromServer());
        body.put("toServer", serverSwitch.toServer());
        putEventEnvelope(body, serverSwitch.serverId(), serverSwitch.serverName(), serverSwitch.timestamp());
        return event("server_switch", body);
    }

    public static Frame status(StatusBody status) {
        ObjectNode body = (ObjectNode) statusSnapshotNode(status);
        putEventEnvelope(body, status.serverId(), status.serverName(), status.timestamp());
        return event("status", body);
    }

    public static Frame serverStart(ServerLifecycleBody lifecycle) {
        return event("server_start", serverLifecycleNode(lifecycle));
    }

    public static Frame serverStop(ServerLifecycleBody lifecycle) {
        return event("server_stop", serverLifecycleNode(lifecycle));
    }

    public static Frame bindingsUpdated(BindingsUpdatedBody updated) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.set("channelBindings", stringArray(updated.channelBindings()));
        putEventEnvelope(body, updated.serverId(), updated.serverName(), updated.timestamp());
        return event("bindings_updated", body);
    }

    public static Frame commandResult(String id, CommandResultBody result) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", result.ok());
        if (result.ok()) {
            if (result.output() != null) {
                body.set("output", stringArray(result.output()));
            }
            if (result.chunkIndex() != null) {
                body.put("chunkIndex", result.chunkIndex());
            }
            if (result.totalChunks() != null) {
                body.put("totalChunks", result.totalChunks());
            }
            if (result.isFinal() != null) {
                body.put("isFinal", result.isFinal());
            }
        } else {
            body.put("error", result.error());
            putOptionalString(body, "code", result.code());
        }
        return new Frame("command_result", id, header("command_result", id), body);
    }

    public static Frame queryResult(String id, QueryResultBody result) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", result.ok());
        if (result.ok()) {
            body.put("kind", result.kind());
            body.set("data", result.data());
        } else {
            body.put("error", result.error());
            putOptionalString(body, "code", result.code());
        }
        return new Frame("query_result", id, header("query_result", id), body);
    }

    /** 未知请求帧的回执：同 id 的 `<type>_result` {ok:false, error:"unknown frame type", code:"UNKNOWN_FRAME_TYPE"}。 */
    public static Frame unknownFrameResult(String type, String id) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", false);
        body.put("error", UNKNOWN_FRAME_TYPE);
        body.put("code", ErrorCodes.UNKNOWN_FRAME_TYPE);
        String resultType = type + "_result";
        return new Frame(resultType, id, header(resultType, id), body);
    }

    /** 已知非 hello 请求帧参数校验失败回执：同 id 的 `<type>_result` {ok:false, error, code:"INVALID_PARAMS"}。 */
    public static Frame invalidParamsResult(String type, String id, String error) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        body.put("ok", false);
        body.put("error", error != null && !error.isEmpty() ? error : "invalid params");
        body.put("code", ErrorCodes.INVALID_PARAMS);
        String resultType = type + "_result";
        return new Frame(resultType, id, header(resultType, id), body);
    }

    /** status 快照节点（query_result kind=status 的 data 形状，不含事件信封字段）。 */
    public static JsonNode statusSnapshotNode(StatusBody status) {
        ObjectNode node = Json.MAPPER.createObjectNode();
        node.set("tps", tpsNode(status.tps()));
        node.put("onlinePlayers", status.onlinePlayers());
        node.put("uptimeSeconds", status.uptimeSeconds());
        if (status.players() != null) {
            node.set("players", stringArray(status.players()));
        }
        return node;
    }

    /** 兼容入口：等同 {@link #statusSnapshotNode(StatusBody)}。 */
    public static JsonNode statusNode(StatusBody status) {
        return statusSnapshotNode(status);
    }

    private static ObjectNode serverLifecycleNode(ServerLifecycleBody lifecycle) {
        ObjectNode body = Json.MAPPER.createObjectNode();
        if (lifecycle != null) {
            putEventEnvelope(body, lifecycle.serverId(), lifecycle.serverName(), lifecycle.timestamp());
        }
        return body;
    }

    private static void putEventEnvelope(ObjectNode body, String serverId, String serverName, Long timestamp) {
        putOptionalString(body, "serverId", serverId);
        putOptionalString(body, "serverName", serverName);
        if (timestamp != null) {
            body.put("timestamp", timestamp);
        }
    }

    private static void putOptionalString(ObjectNode body, String field, String value) {
        if (value != null && !value.isEmpty()) {
            body.put(field, value);
        }
    }

    /** 字符串数组节点（query kind=bindings 的 data 形状）。 */
    public static JsonNode stringList(List<String> values) {
        return stringArray(values);
    }

    /** tps 序列化：数学上整数的 double 落为整数（对齐 TS JSON.stringify(20) → "20"）。 */
    private static JsonNode tpsNode(double tps) {
        if (tps == Math.rint(tps) && Math.abs(tps) <= Long.MAX_VALUE) {
            return Json.MAPPER.getNodeFactory().numberNode((long) tps);
        }
        return Json.MAPPER.getNodeFactory().numberNode(tps);
    }

    private static ArrayNode stringArray(List<String> values) {
        ArrayNode array = Json.MAPPER.createArrayNode();
        values.forEach(array::add);
        return array;
    }

    private static Frame event(String type, ObjectNode body) {
        return new Frame(type, null, header(type, null), body);
    }

    private static ObjectNode header(String type, String id) {
        ObjectNode header = Json.MAPPER.createObjectNode();
        header.put("type", type);
        if (id != null) {
            header.put("id", id);
        }
        return header;
    }
}
