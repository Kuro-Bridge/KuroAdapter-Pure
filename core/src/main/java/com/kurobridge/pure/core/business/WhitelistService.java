// 白名单自助与审批业务服务：通过 WhitelistGateway 打通群内自助绑定、审批流与管理员结构化白名单操作
package com.kurobridge.pure.core.business;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kurobridge.pure.core.protocol.message.CommandBody;
import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;

/**
 * 白名单自助与审批服务（零平台 API，通过 {@link WhitelistGateway} 对接 Bukkit/Paper 原生 whitelist）：
 *
 * <ul>
 *   <li>普通群友自助命令（需 {@code whitelist.selfService=true} 且来源频道已绑定）：
 *       {@code [kb] whitelist bind <player>}、{@code [kb] whitelist unbind [player]}、{@code [kb] whitelist me}；</li>
 *   <li>审批流管理命令（需经 {@link AdminTable#canExecute} 鉴权）：
 *       {@code [kb] whitelist pending}、{@code [kb] whitelist approve <player>}、{@code [kb] whitelist reject <player>}；</li>
 *   <li>管理员/授权结构化白名单命令（经 {@link WhitelistGateway} 执行）：
 *       {@code [kb] whitelist list}、{@code [kb] whitelist add <player>}、{@code [kb] whitelist remove <player>}。</li>
 * </ul>
 *
 * <p>当未注入可用 {@link WhitelistGateway} 时，原生 {@code whitelist add/remove/list} 放行回退到默认命令执行器，
 * 保持代理端（Bungee/Velocity）与旧测试完全向后兼容。
 */
public final class WhitelistService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final WhitelistGateway gateway;
    private final Path stateFile;
    private final KbLogger logger;
    private final Object lock = new Object();

    private volatile PureConfig.WhitelistConfig config;
    private volatile Pattern usernamePattern;

    /** userKey (channel + ":" + userId) → bound player names (original casing, insertion order). */
    private final Map<String, List<String>> bindingsByUser = new LinkedHashMap<>();

    /** lowerCase(player) → userKey. */
    private final Map<String, String> ownerByPlayerLower = new LinkedHashMap<>();

    /** lowerCase(player) → pending approval request. */
    private final Map<String, PendingRequest> pendingByPlayerLower = new LinkedHashMap<>();

    public WhitelistService(WhitelistGateway gateway, PureConfig.WhitelistConfig config, KbLogger logger) {
        this(gateway, config, null, logger);
    }

    public WhitelistService(
            WhitelistGateway gateway, PureConfig.WhitelistConfig config, Path stateFile, KbLogger logger) {
        this.gateway = gateway;
        this.stateFile = stateFile;
        this.logger = Objects.requireNonNull(logger, "logger");
        updateConfig(config);
        loadStateIfPresent();
    }

    /** 热重载白名单配置。 */
    public void updateConfig(PureConfig.WhitelistConfig next) {
        PureConfig.WhitelistConfig effective = next == null ? PureConfig.WhitelistConfig.defaults() : next;
        this.config = effective;
        this.usernamePattern = Pattern.compile(effective.usernameRegex());
    }

    /** 是否已接入可用的白名单网关。 */
    public boolean isGatewayAvailable() {
        return gateway != null && gateway != WhitelistGateway.EMPTY;
    }

    /**
     * 尝试按结构化白名单命令处理。
     *
     * @return 若匹配白名单路由返回结果 future；否则返回 {@code null} 交由常规命令通道处理
     */
    public CompletableFuture<CommandResultBody> tryHandle(CommandBody body, AdminTable admins, boolean channelBound) {
        String normalized = AdminTable.normalizeCommand(body.command());
        if (normalized.isEmpty()) {
            return null;
        }
        String[] tokens = normalized.split("\\s+");
        int idx = 0;
        boolean explicitPrefix = false;
        if (tokens.length >= 2 && "kb".equalsIgnoreCase(tokens[0]) && "whitelist".equalsIgnoreCase(tokens[1])) {
            idx = 2;
            explicitPrefix = true;
        } else if ("whitelist".equalsIgnoreCase(tokens[0])) {
            idx = 1;
        } else {
            return null;
        }

        if (idx >= tokens.length) {
            if (explicitPrefix) {
                return CompletableFuture.completedFuture(CommandResultBody.failure(
                        "用法：kb whitelist <bind|unbind|me|list|add|remove|pending|approve|reject> [玩家名]"));
            }
            return null;
        }

        String sub = tokens[idx].toLowerCase(Locale.ROOT);
        boolean selfServiceSub = "bind".equals(sub) || "unbind".equals(sub) || "me".equals(sub);
        boolean approvalSub = "pending".equals(sub) || "approve".equals(sub) || "reject".equals(sub);
        boolean standardSub = "list".equals(sub) || "add".equals(sub) || "remove".equals(sub);

        if (!selfServiceSub && !approvalSub && !standardSub) {
            return null;
        }

        if (!isGatewayAvailable()) {
            if (!explicitPrefix && standardSub) {
                // 未接白名单网关时，原生 whitelist list/add/remove 回退常规命令通道，保持向后兼容
                return null;
            }
            return CompletableFuture.completedFuture(CommandResultBody.failure("白名单网关未启用（当前平台不支持结构化白名单操作）"));
        }

        String channel = body.source().channel();
        String userId = body.source().userId();
        String arg = idx + 1 < tokens.length ? tokens[idx + 1] : null;
        boolean hasExtraArgs = idx + 2 < tokens.length;

        if (selfServiceSub) {
            return handleSelfService(sub, arg, hasExtraArgs, channel, userId, admins, channelBound);
        }

        // approvalSub / standardSub 均走统一 AdminTable 权限判定
        if (!admins.canExecute(channel, userId, normalized, channelBound)) {
            logger.warn(String.format("白名单管理命令被拒绝：channel=%s userId=%s command=%s", channel, userId, body.command()));
            return CompletableFuture.completedFuture(CommandResultBody.failure("forbidden"));
        }

        if (approvalSub) {
            return handleApproval(sub, arg, hasExtraArgs);
        }
        return handleStandard(sub, arg, hasExtraArgs);
    }

    private CompletableFuture<CommandResultBody> handleSelfService(
            String sub,
            String arg,
            boolean hasExtraArgs,
            String channel,
            String userId,
            AdminTable admins,
            boolean channelBound) {
        if (!channelBound && !admins.isPrivileged(channel, userId)) {
            logger.warn(String.format("未绑定频道尝试自助白名单操作被拒绝：channel=%s userId=%s sub=%s", channel, userId, sub));
            return CompletableFuture.completedFuture(CommandResultBody.failure("forbidden"));
        }
        PureConfig.WhitelistConfig currentConfig = this.config;
        if (!currentConfig.selfService()) {
            logger.warn(String.format("自助白名单未开启，拒绝请求：channel=%s userId=%s sub=%s", channel, userId, sub));
            return CompletableFuture.completedFuture(CommandResultBody.failure("白名单自助绑定未开启"));
        }

        if ("me".equals(sub)) {
            return handleMe(channel, userId);
        }
        if ("bind".equals(sub)) {
            if (arg == null || hasExtraArgs) {
                return CompletableFuture.completedFuture(CommandResultBody.failure("用法：whitelist bind <玩家名>"));
            }
            return handleBind(channel, userId, arg, currentConfig);
        }
        // unbind
        if (hasExtraArgs) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("用法：whitelist unbind [玩家名]"));
        }
        return handleUnbind(channel, userId, arg);
    }

    private CompletableFuture<CommandResultBody> handleMe(String channel, String userId) {
        String userKey = userKey(channel, userId);
        List<String> lines = new ArrayList<>();
        synchronized (lock) {
            List<String> bound = bindingsByUser.get(userKey);
            if (bound == null || bound.isEmpty()) {
                lines.add("已绑定白名单：无");
            } else {
                lines.add("已绑定白名单：" + String.join(", ", bound));
            }
            List<String> pending = new ArrayList<>();
            for (PendingRequest req : pendingByPlayerLower.values()) {
                if (userKey.equals(userKey(req.channel, req.userId))) {
                    pending.add(req.player);
                }
            }
            if (!pending.isEmpty()) {
                lines.add("待审批申请：" + String.join(", ", pending));
            }
        }
        return CompletableFuture.completedFuture(CommandResultBody.success(lines));
    }

    private CompletableFuture<CommandResultBody> handleBind(
            String channel, String userId, String player, PureConfig.WhitelistConfig currentConfig) {
        if (!isValidUsername(player)) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("非法玩家名：" + player));
        }
        String userKey = userKey(channel, userId);
        String playerLower = player.toLowerCase(Locale.ROOT);

        synchronized (lock) {
            String existingOwner = ownerByPlayerLower.get(playerLower);
            if (existingOwner != null) {
                if (existingOwner.equals(userKey)) {
                    return CompletableFuture.completedFuture(CommandResultBody.failure("你已绑定该玩家：" + player));
                }
                return CompletableFuture.completedFuture(CommandResultBody.failure("玩家 " + player + " 已被其他用户绑定"));
            }

            List<String> userBindings = bindingsByUser.get(userKey);
            int boundCount = userBindings == null ? 0 : userBindings.size();
            int maxBindings = currentConfig.maxBindingsPerUser();
            if (maxBindings > 0 && boundCount >= maxBindings) {
                return CompletableFuture.completedFuture(
                        CommandResultBody.failure("已达到最大绑定数量上限（" + maxBindings + "），请先解绑或联系管理员"));
            }

            if (currentConfig.requireApproval()) {
                if (pendingByPlayerLower.containsKey(playerLower)) {
                    return CompletableFuture.completedFuture(
                            CommandResultBody.failure("玩家 " + player + " 已有待审批的白名单申请"));
                }
                pendingByPlayerLower.put(playerLower, new PendingRequest(channel, userId, player));
                saveStateSafely();
                return CompletableFuture.completedFuture(
                        CommandResultBody.success(Collections.singletonList("已提交白名单申请：" + player + "，等待管理员审批")));
            }
        }

        return gateway.add(player).handle((ignored, error) -> {
            if (error != null) {
                return CommandResultBody.failure("白名单添加失败：" + rootMessage(error));
            }
            synchronized (lock) {
                recordBindingLocked(userKey, player);
                saveStateSafely();
            }
            return CommandResultBody.success(Collections.singletonList("已自助绑定白名单：" + player));
        });
    }

    private CompletableFuture<CommandResultBody> handleUnbind(String channel, String userId, String requestedPlayer) {
        String userKey = userKey(channel, userId);
        final String targetPlayer;
        synchronized (lock) {
            List<String> bound = bindingsByUser.get(userKey);
            if (bound == null || bound.isEmpty()) {
                return CompletableFuture.completedFuture(CommandResultBody.failure("未找到你的白名单绑定记录"));
            }
            if (requestedPlayer == null) {
                if (bound.size() > 1) {
                    return CompletableFuture.completedFuture(
                            CommandResultBody.failure("你绑定了多个账号，请指定玩家名：whitelist unbind <玩家名>"));
                }
                targetPlayer = bound.get(0);
            } else {
                String found = null;
                for (String existing : bound) {
                    if (existing.equalsIgnoreCase(requestedPlayer)) {
                        found = existing;
                        break;
                    }
                }
                if (found == null) {
                    return CompletableFuture.completedFuture(CommandResultBody.failure("你未绑定玩家：" + requestedPlayer));
                }
                targetPlayer = found;
            }
        }

        return gateway.remove(targetPlayer).handle((ignored, error) -> {
            if (error != null) {
                return CommandResultBody.failure("白名单移除失败：" + rootMessage(error));
            }
            synchronized (lock) {
                removePlayerRecordLocked(targetPlayer);
                saveStateSafely();
            }
            return CommandResultBody.success(Collections.singletonList("已解除白名单绑定：" + targetPlayer));
        });
    }

    private CompletableFuture<CommandResultBody> handleApproval(String sub, String arg, boolean hasExtraArgs) {
        if ("pending".equals(sub)) {
            List<String> lines = new ArrayList<>();
            synchronized (lock) {
                for (PendingRequest req : pendingByPlayerLower.values()) {
                    lines.add(req.player + " (channel=" + req.channel + ", user=" + req.userId + ")");
                }
            }
            if (lines.isEmpty()) {
                return CompletableFuture.completedFuture(
                        CommandResultBody.success(Collections.singletonList("当前无待审批的白名单申请")));
            }
            return CompletableFuture.completedFuture(CommandResultBody.success(lines));
        }

        if (arg == null || hasExtraArgs) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("用法：whitelist " + sub + " <玩家名>"));
        }

        String playerLower = arg.toLowerCase(Locale.ROOT);
        if ("reject".equals(sub)) {
            PendingRequest removed;
            synchronized (lock) {
                removed = pendingByPlayerLower.remove(playerLower);
                if (removed != null) {
                    saveStateSafely();
                }
            }
            if (removed == null) {
                return CompletableFuture.completedFuture(CommandResultBody.failure("未找到待审批的白名单申请：" + arg));
            }
            return CompletableFuture.completedFuture(
                    CommandResultBody.success(Collections.singletonList("已拒绝白名单申请：" + removed.player)));
        }

        // approve
        final PendingRequest request;
        synchronized (lock) {
            request = pendingByPlayerLower.get(playerLower);
        }
        if (request == null) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("未找到待审批的白名单申请：" + arg));
        }

        return gateway.add(request.player).handle((ignored, error) -> {
            if (error != null) {
                return CommandResultBody.failure("白名单添加失败：" + rootMessage(error));
            }
            synchronized (lock) {
                pendingByPlayerLower.remove(playerLower);
                recordBindingLocked(userKey(request.channel, request.userId), request.player);
                saveStateSafely();
            }
            return CommandResultBody.success(Collections.singletonList("已审批通过并添加白名单：" + request.player));
        });
    }

    private CompletableFuture<CommandResultBody> handleStandard(String sub, String arg, boolean hasExtraArgs) {
        if ("list".equals(sub)) {
            return gateway.list().handle((lines, error) -> {
                if (error != null) {
                    return CommandResultBody.failure("查询白名单失败：" + rootMessage(error));
                }
                if (lines == null || lines.isEmpty()) {
                    return CommandResultBody.success(Collections.singletonList("当前白名单为空"));
                }
                return CommandResultBody.success(lines);
            });
        }

        if (arg == null || hasExtraArgs) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("用法：whitelist " + sub + " <玩家名>"));
        }
        if (!isValidUsername(arg)) {
            return CompletableFuture.completedFuture(CommandResultBody.failure("非法玩家名：" + arg));
        }

        if ("add".equals(sub)) {
            return gateway.add(arg).handle((ignored, error) -> {
                if (error != null) {
                    return CommandResultBody.failure("白名单添加失败：" + rootMessage(error));
                }
                return CommandResultBody.success(Collections.singletonList("已添加白名单：" + arg));
            });
        }

        // remove
        return gateway.remove(arg).handle((ignored, error) -> {
            if (error != null) {
                return CommandResultBody.failure("白名单移除失败：" + rootMessage(error));
            }
            synchronized (lock) {
                removePlayerRecordLocked(arg);
                pendingByPlayerLower.remove(arg.toLowerCase(Locale.ROOT));
                saveStateSafely();
            }
            return CommandResultBody.success(Collections.singletonList("已移除白名单：" + arg));
        });
    }

    private boolean isValidUsername(String player) {
        return player != null && usernamePattern.matcher(player).matches();
    }

    private void recordBindingLocked(String userKey, String player) {
        String playerLower = player.toLowerCase(Locale.ROOT);
        ownerByPlayerLower.put(playerLower, userKey);
        List<String> list = bindingsByUser.get(userKey);
        if (list == null) {
            list = new ArrayList<>();
            bindingsByUser.put(userKey, list);
        }
        for (String existing : list) {
            if (existing.equalsIgnoreCase(player)) {
                return;
            }
        }
        list.add(player);
    }

    private void removePlayerRecordLocked(String player) {
        String playerLower = player.toLowerCase(Locale.ROOT);
        String owner = ownerByPlayerLower.remove(playerLower);
        if (owner == null) {
            return;
        }
        List<String> list = bindingsByUser.get(owner);
        if (list != null) {
            list.removeIf(item -> item.equalsIgnoreCase(player));
            if (list.isEmpty()) {
                bindingsByUser.remove(owner);
            }
        }
    }

    private void loadStateIfPresent() {
        if (stateFile == null || !Files.isRegularFile(stateFile)) {
            return;
        }
        try {
            String json = new String(Files.readAllBytes(stateFile), StandardCharsets.UTF_8);
            JsonNode root = MAPPER.readTree(json);
            if (root == null || !root.isObject()) {
                return;
            }
            synchronized (lock) {
                JsonNode bindingsNode = root.get("bindings");
                if (bindingsNode != null && bindingsNode.isObject()) {
                    for (Map.Entry<String, JsonNode> entry : bindingsNode.properties()) {
                        if (entry.getValue().isArray()) {
                            for (JsonNode playerNode : entry.getValue()) {
                                if (playerNode.isTextual()
                                        && !playerNode.asText().isEmpty()) {
                                    recordBindingLocked(entry.getKey(), playerNode.asText());
                                }
                            }
                        }
                    }
                }
                JsonNode pendingNode = root.get("pending");
                if (pendingNode != null && pendingNode.isArray()) {
                    for (JsonNode item : pendingNode) {
                        if (item.isObject()) {
                            JsonNode ch = item.get("channel");
                            JsonNode uid = item.get("userId");
                            JsonNode pl = item.get("player");
                            if (ch != null
                                    && ch.isTextual()
                                    && uid != null
                                    && uid.isTextual()
                                    && pl != null
                                    && pl.isTextual()
                                    && !pl.asText().isEmpty()) {
                                pendingByPlayerLower.put(
                                        pl.asText().toLowerCase(Locale.ROOT),
                                        new PendingRequest(ch.asText(), uid.asText(), pl.asText()));
                            }
                        }
                    }
                }
            }
        } catch (IOException unreadable) {
            logger.warn("读取白名单绑定状态文件失败（将从空状态继续）：" + unreadable.getMessage());
        }
    }

    private void saveStateSafely() {
        if (stateFile == null) {
            return;
        }
        try {
            ObjectNode root = MAPPER.createObjectNode();
            ObjectNode bindingsNode = root.putObject("bindings");
            for (Map.Entry<String, List<String>> entry : bindingsByUser.entrySet()) {
                ArrayNode arr = bindingsNode.putArray(entry.getKey());
                for (String player : entry.getValue()) {
                    arr.add(player);
                }
            }
            ArrayNode pendingNode = root.putArray("pending");
            for (PendingRequest req : pendingByPlayerLower.values()) {
                ObjectNode item = pendingNode.addObject();
                item.put("channel", req.channel);
                item.put("userId", req.userId);
                item.put("player", req.player);
            }
            Path parent = stateFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            byte[] bytes = MAPPER.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(root)
                    .getBytes(StandardCharsets.UTF_8);
            Files.write(stateFile, bytes);
        } catch (IOException ioFailure) {
            logger.warn("保存白名单绑定状态文件失败：" + ioFailure.getMessage());
        }
    }

    private static String userKey(String channel, String userId) {
        return channel + ":" + userId;
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static final class PendingRequest {
        final String channel;
        final String userId;
        final String player;

        PendingRequest(String channel, String userId, String player) {
            this.channel = channel;
            this.userId = userId;
            this.player = player;
        }
    }
}
