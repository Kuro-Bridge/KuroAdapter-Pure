// 管理员与细粒度命令权限判定表：支持管理员白/黑名单、命名权限组与普通群友安全命令白名单
package com.kurobridge.pure.core.business;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 细粒度命令权限表（数据源 {@link PureConfig#admins()} + {@link PureConfig#commands()}）。
 *
 * <p>判定规则（不可变，热重载时重建实例并经 {@link BridgeRelay#replaceAdmins(AdminTable)} 原子换入）：
 * <ol>
 *   <li>规范化命令文本（去除首尾空白与前导 {@code /}）；空串一律拒绝；</li>
 *   <li>命中全局黑名单 {@code commands.denied} → 一律拒绝；</li>
 *   <li>命中 {@code admins} 频道映射：命中其 {@code deniedCommands} → 拒绝；否则 {@code allowedCommands}
 *       为空（向后兼容旧配置 = 全放行）或命中 → 放行；</li>
 *   <li>命中 {@code commands.groups} 权限组（用户匹配且组的 channels 为空或包含当前频道）：
 *       任一命中组的 {@code deniedCommands} 命中 → 拒绝；否则任一命中组的 {@code allowedCommands}
 *       为空或命中 → 放行；</li>
 *   <li>普通群友（非管理员/非权限组，且所在频道已绑定）：命中 {@code commands.publicAllowed} → 放行；</li>
 *   <li>其余情况 → 拒绝（{@code forbidden}）。</li>
 * </ol>
 *
 * <p>单条命令规则支持三种语法：
 * <ul>
 *   <li>{@code regex:<expr>}：大小写不敏感正则匹配；</li>
 *   <li>含 {@code *} 或 {@code ?}：大小写不敏感通配符整串匹配（如 {@code *}、{@code whitelist *}）；</li>
 *   <li>普通文本：大小写不敏感精确或词边界前缀匹配（如 {@code list} 匹配 {@code list} 与 {@code list uuids}，
 *       不误匹配 {@code listen}）。</li>
 * </ul>
 */
public final class AdminTable {

    private final Map<String, CompiledAdminEntry> adminsByChannel;
    private final List<CompiledGroup> groups;
    private final List<CommandRule> publicAllowed;
    private final List<CommandRule> globalDenied;

    public AdminTable(List<PureConfig.AdminMapping> admins) {
        this(admins, PureConfig.CommandPolicyConfig.defaults());
    }

    public AdminTable(List<PureConfig.AdminMapping> admins, PureConfig.CommandPolicyConfig policy) {
        Objects.requireNonNull(admins, "admins");
        PureConfig.CommandPolicyConfig effectivePolicy =
                policy == null ? PureConfig.CommandPolicyConfig.defaults() : policy;

        Map<String, CompiledAdminEntry> byChannel = new LinkedHashMap<>();
        for (PureConfig.AdminMapping mapping : admins) {
            byChannel.putIfAbsent(
                    mapping.channel(),
                    new CompiledAdminEntry(
                            Collections.unmodifiableSet(new HashSet<>(mapping.users())),
                            compileRules(mapping.allowedCommands()),
                            compileRules(mapping.deniedCommands())));
        }
        this.adminsByChannel = Collections.unmodifiableMap(new LinkedHashMap<>(byChannel));

        List<CompiledGroup> compiledGroups =
                new ArrayList<>(effectivePolicy.groups().size());
        for (PureConfig.CommandGroup group : effectivePolicy.groups()) {
            compiledGroups.add(new CompiledGroup(
                    Collections.unmodifiableSet(new HashSet<>(group.channels())),
                    Collections.unmodifiableSet(new HashSet<>(group.users())),
                    compileRules(group.allowedCommands()),
                    compileRules(group.deniedCommands())));
        }
        this.groups = Collections.unmodifiableList(compiledGroups);
        this.publicAllowed = compileRules(effectivePolicy.publicAllowed());
        this.globalDenied = compileRules(effectivePolicy.denied());
    }

    /** 是否在 admins 映射表中（保留既有语义；command 完整鉴权请走 {@link #canExecute}）。 */
    public boolean isAdmin(String channel, String userId) {
        if (channel == null || userId == null) {
            return false;
        }
        CompiledAdminEntry entry = adminsByChannel.get(channel);
        return entry != null && entry.users.contains(userId);
    }

    /** 是否属于管理员表或任一匹配该频道的权限组。 */
    public boolean isPrivileged(String channel, String userId) {
        if (isAdmin(channel, userId)) {
            return true;
        }
        if (channel == null || userId == null) {
            return false;
        }
        for (CompiledGroup group : groups) {
            if (group.matchesUser(channel, userId)) {
                return true;
            }
        }
        return false;
    }

    /** 判定来源是否允许执行给定命令（默认视为频道已绑定，便于独立单测）。 */
    public boolean canExecute(String channel, String userId, String command) {
        return canExecute(channel, userId, command, true);
    }

    /**
     * 判定来源是否允许执行给定命令。
     *
     * @param channelBound 来源频道是否在绑定表中（普通群友 {@code publicAllowed} 仅在绑定频道生效）
     */
    public boolean canExecute(String channel, String userId, String command, boolean channelBound) {
        String normalized = normalizeCommand(command);
        if (normalized.isEmpty()) {
            return false;
        }
        if (matchesAny(globalDenied, normalized)) {
            return false;
        }

        if (channel != null && userId != null) {
            CompiledAdminEntry adminEntry = adminsByChannel.get(channel);
            if (adminEntry != null && adminEntry.users.contains(userId)) {
                if (matchesAny(adminEntry.denied, normalized)) {
                    return false;
                }
                if (adminEntry.allowed.isEmpty() || matchesAny(adminEntry.allowed, normalized)) {
                    return true;
                }
            }

            boolean groupAllowed = false;
            for (CompiledGroup group : groups) {
                if (!group.matchesUser(channel, userId)) {
                    continue;
                }
                if (matchesAny(group.denied, normalized)) {
                    return false;
                }
                if (group.allowed.isEmpty() || matchesAny(group.allowed, normalized)) {
                    groupAllowed = true;
                }
            }
            if (groupAllowed) {
                return true;
            }
        }

        return channelBound && matchesAny(publicAllowed, normalized);
    }

    /** 规范化命令文本：去首尾空白并剥离前导斜杠（如 {@code " /list "} → {@code "list"}）。 */
    public static String normalizeCommand(String command) {
        if (command == null) {
            return "";
        }
        String trimmed = command.trim();
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }

    private static List<CommandRule> compileRules(List<String> rawRules) {
        if (rawRules == null || rawRules.isEmpty()) {
            return Collections.emptyList();
        }
        List<CommandRule> compiled = new ArrayList<>(rawRules.size());
        for (String raw : rawRules) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim();
            if (!trimmed.isEmpty()) {
                compiled.add(CommandRule.compile(trimmed));
            }
        }
        return Collections.unmodifiableList(compiled);
    }

    private static boolean matchesAny(List<CommandRule> rules, String normalizedCommand) {
        for (CommandRule rule : rules) {
            if (rule.matches(normalizedCommand)) {
                return true;
            }
        }
        return false;
    }

    private static final class CompiledAdminEntry {
        final Set<String> users;
        final List<CommandRule> allowed;
        final List<CommandRule> denied;

        CompiledAdminEntry(Set<String> users, List<CommandRule> allowed, List<CommandRule> denied) {
            this.users = users;
            this.allowed = allowed;
            this.denied = denied;
        }
    }

    private static final class CompiledGroup {
        final Set<String> channels;
        final Set<String> users;
        final List<CommandRule> allowed;
        final List<CommandRule> denied;

        CompiledGroup(Set<String> channels, Set<String> users, List<CommandRule> allowed, List<CommandRule> denied) {
            this.channels = channels;
            this.users = users;
            this.allowed = allowed;
            this.denied = denied;
        }

        boolean matchesUser(String channel, String userId) {
            return users.contains(userId) && (channels.isEmpty() || channels.contains(channel));
        }
    }

    private static final class CommandRule {

        private final String prefixLower;
        private final Pattern regex;
        private final boolean regexFind;

        private CommandRule(String prefixLower, Pattern regex, boolean regexFind) {
            this.prefixLower = prefixLower;
            this.regex = regex;
            this.regexFind = regexFind;
        }

        static CommandRule compile(String raw) {
            if (raw.startsWith("regex:")) {
                String expr = raw.substring("regex:".length());
                return new CommandRule(null, Pattern.compile(expr, Pattern.CASE_INSENSITIVE), true);
            }
            String normalizedRule = normalizeCommand(raw);
            if (normalizedRule.indexOf('*') >= 0 || normalizedRule.indexOf('?') >= 0) {
                return new CommandRule(null, wildcardToPattern(normalizedRule), false);
            }
            return new CommandRule(normalizedRule.toLowerCase(Locale.ROOT), null, false);
        }

        boolean matches(String normalizedCommand) {
            if (regex != null) {
                return regexFind
                        ? regex.matcher(normalizedCommand).find()
                        : regex.matcher(normalizedCommand).matches();
            }
            if (prefixLower.isEmpty()) {
                return false;
            }
            String cmdLower = normalizedCommand.toLowerCase(Locale.ROOT);
            return cmdLower.equals(prefixLower) || cmdLower.startsWith(prefixLower + " ");
        }

        private static Pattern wildcardToPattern(String wildcard) {
            StringBuilder sb = new StringBuilder(wildcard.length() + 8);
            sb.append('^');
            for (int i = 0; i < wildcard.length(); i++) {
                char c = wildcard.charAt(i);
                if (c == '*') {
                    sb.append(".*");
                } else if (c == '?') {
                    sb.append('.');
                } else {
                    if ("\\[]{}()^$.|+?".indexOf(c) >= 0) {
                        sb.append('\\');
                    }
                    sb.append(c);
                }
            }
            sb.append('$');
            return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        }
    }
}
