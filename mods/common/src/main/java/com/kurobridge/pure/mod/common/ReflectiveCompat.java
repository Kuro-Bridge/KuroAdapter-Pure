// 跨版本反射/MethodHandle 兼容层：屏蔽 1.20.1~1.21.11 与 26.1+ 之间的构造器/权限/Profile 签名差异
package com.kurobridge.pure.mod.common;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 模组端跨版本反射/MethodHandle 兼容工具（无 MC 编译期依赖，可独立单测）。
 *
 * <ul>
 *   <li>{@link #cloneCommandSourceStack}：基于字段类型匹配克隆 {@code CommandSourceStack} 并替换
 *       {@code CommandSource}，不依赖任何混淆或 Mojmap 字段名，兼容 {@code int permissionLevel}
 *       （1.20.1~1.21.10）与 {@code PermissionSet}（1.21.11 / 26.1+）；</li>
 *   <li>{@link #extractGameProfileName}：兼容 Authlib 1.21.8- {@code getName()} 与 1.21.9+/26.x
 *       record {@code name()}；</li>
 *   <li>{@link #checkOptionalFabricPermission}：软探测 {@code fabric-permissions-api-v0}，未安装时
 *       返回 {@link Optional#empty()}；</li>
 *   <li>{@link #hasPermissionLevelFallback}：在 1.21.11+ 移除 {@code hasPermission(int)} 时的兜底
 *       权限探测。</li>
 * </ul>
 */
public final class ReflectiveCompat {

    private static final String FABRIC_PERMISSIONS_CLASS = "me.lucko.fabric.api.permissions.v0.Permissions";

    private static volatile boolean fabricPermissionsProbed;
    private static volatile MethodHandle fabricPermissionsCheckHandle;

    private ReflectiveCompat() {}

    /**
     * 克隆一个 {@code CommandSourceStack} 实例并将首个 {@code CommandSource} 参数替换为
     * {@code customSource}。
     *
     * <p>优先寻找以 {@code commandSourceClass} 为首参的公开 9 参构造器（MC 1.20.1 ~ 26.x 保持不变），
     * 若结构进一步演进则退回任意以 {@code commandSourceClass} 为首参的最短构造器；各其余参数按类型从
     * {@code baseStack} 的实例字段中按声明顺序提取，彻底规避混淆字段名依赖。
     */
    @SuppressWarnings("unchecked")
    public static <T> T cloneCommandSourceStack(T baseStack, Class<?> commandSourceClass, Object customSource) {
        Objects.requireNonNull(baseStack, "baseStack");
        Objects.requireNonNull(commandSourceClass, "commandSourceClass");
        Objects.requireNonNull(customSource, "customSource");

        Class<?> stackClass = baseStack.getClass();
        Constructor<?> targetCtor = selectCommandSourceConstructor(stackClass, commandSourceClass);
        if (targetCtor == null) {
            throw new IllegalStateException(
                    "未在 " + stackClass.getName() + " 中找到以 " + commandSourceClass.getName() + " 为首参的构造器");
        }

        List<Field> instanceFields = collectInstanceFields(stackClass);
        Class<?>[] paramTypes = targetCtor.getParameterTypes();
        Object[] args = new Object[paramTypes.length];
        args[0] = customSource;

        boolean[] fieldUsed = new boolean[instanceFields.size()];
        // 标记 baseStack 上的 CommandSource 字段为已消费，避免误匹配
        for (int i = 0; i < instanceFields.size(); i++) {
            if (commandSourceClass.isAssignableFrom(instanceFields.get(i).getType())) {
                fieldUsed[i] = true;
                break;
            }
        }

        for (int p = 1; p < paramTypes.length; p++) {
            Class<?> expected = paramTypes[p];
            int matchIndex = findMatchingField(instanceFields, fieldUsed, expected);
            if (matchIndex >= 0) {
                fieldUsed[matchIndex] = true;
                Field field = instanceFields.get(matchIndex);
                try {
                    field.setAccessible(true);
                    args[p] = field.get(baseStack);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("读取 CommandSourceStack 字段失败：" + field, e);
                }
            } else {
                args[p] = defaultValue(expected);
            }
        }

        try {
            targetCtor.setAccessible(true);
            return (T) targetCtor.newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("构造 CommandSourceStack 失败：" + targetCtor, e);
        }
    }

    /**
     * 兼容提取 Authlib {@code GameProfile} 名称（Authlib 不参与 Intermediary 混淆）：
     * 1.21.9+/26.x record {@code name()} 或 1.20.1~1.21.8 {@code getName()}。
     */
    public static String extractGameProfileName(Object gameProfile) {
        if (gameProfile == null) {
            return "";
        }
        Class<?> type = gameProfile.getClass();
        for (String methodName : new String[] {"name", "getName"}) {
            try {
                Method method = type.getMethod(methodName);
                Object value = method.invoke(gameProfile);
                if (value instanceof String name) {
                    return name;
                }
            } catch (NoSuchMethodException ignored) {
                // 尝试下一个候选方法名
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("读取 GameProfile 名称失败", e);
            }
        }
        return "";
    }

    /**
     * 兼容提取 Authlib {@code GameProfile} 或 MC 1.21.9+ {@code NameAndId} 的 UUID：
     * 1.21.9+/26.x record {@code id()} 或 1.20.1~1.21.8 {@code getId()}。
     */
    public static UUID extractProfileUuid(Object profileOrNameAndId) {
        if (profileOrNameAndId == null) {
            return null;
        }
        Class<?> type = profileOrNameAndId.getClass();
        for (String methodName : new String[] {"id", "getId"}) {
            try {
                Method method = type.getMethod(methodName);
                Object value = method.invoke(profileOrNameAndId);
                if (value instanceof UUID uuid) {
                    return uuid;
                }
            } catch (NoSuchMethodException ignored) {
                // 尝试下一个候选方法名
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("读取 Profile/NameAndId UUID 失败", e);
            }
        }
        return null;
    }

    /**
     * 从 {@code StoredUserEntry}（如 {@code UserBanListEntry}）中提取关联用户的 UUID：
     * 优先调用公开 {@code getUser()}（1.21.9+），否则读取顶层基类 {@code StoredUserEntry} 的唯一实例字段。
     */
    public static UUID extractStoredUserUuid(Object storedUserEntry) {
        if (storedUserEntry == null) {
            return null;
        }
        try {
            Method getUser = storedUserEntry.getClass().getMethod("getUser");
            return extractProfileUuid(getUser.invoke(storedUserEntry));
        } catch (ReflectiveOperationException ignored) {
            // 1.21.1-1.21.8 getUser() 为包私有或 Intermediary 混淆，回退读取顶层 StoredUserEntry 字段
        }
        Class<?> base = storedUserEntry.getClass();
        while (base.getSuperclass() != null && base.getSuperclass() != Object.class) {
            base = base.getSuperclass();
        }
        for (Field field : base.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                try {
                    field.setAccessible(true);
                    UUID uuid = extractProfileUuid(field.get(storedUserEntry));
                    if (uuid != null) {
                        return uuid;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // 忽略不可访问字段
                }
            }
        }
        return null;
    }

    /**
     * 软探测 Fabric 权限 API（{@code fabric-permissions-api-v0}）。
     *
     * @return 若权限 API 可用返回其判定结果；未安装或调用不兼容时返回 {@link Optional#empty()}。
     */
    public static Optional<Boolean> checkOptionalFabricPermission(
            Object commandSourceStack, String permissionNode, int fallbackOpLevel) {
        Objects.requireNonNull(commandSourceStack, "commandSourceStack");
        Objects.requireNonNull(permissionNode, "permissionNode");

        MethodHandle handle = resolveFabricPermissionsHandle(commandSourceStack.getClass());
        if (handle == null) {
            return Optional.empty();
        }
        try {
            boolean allowed = (boolean) handle.invoke(commandSourceStack, permissionNode, fallbackOpLevel);
            return Optional.of(allowed);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /**
     * 1.21.11+ 移除 {@code CommandSourceStack#hasPermission(int)} 时的反射兜底：
     *
     * <ol>
     *   <li>若存在无参 {@code permissions()}（1.21.11+ Mojmap）或返回类型为 {@code PermissionSet}
     *       的权限检查机制，则优先判定；</li>
     *   <li>否则退回检查 {@code opLevel}（若为控制台即无实体源，直接放行）。</li>
     * </ol>
     */
    public static boolean hasPermissionLevelFallback(Object commandSourceStack, boolean isConsole, int minOpLevel) {
        if (isConsole) {
            return true;
        }
        Class<?> stackClass = commandSourceStack.getClass();
        // 尝试查找 hasPermission(int)（不同映射环境下的显式兜底）
        try {
            Method hasPerm = stackClass.getMethod("hasPermission", int.class);
            Object result = hasPerm.invoke(commandSourceStack, minOpLevel);
            if (result instanceof Boolean allowed) {
                return allowed;
            }
        } catch (ReflectiveOperationException ignored) {
            // 继续尝试 1.21.11+ PermissionSet 路径
        }

        // 1.21.11+：尝试遍历 CommandSourceStack 上任意声明的 int 权限级别或 PermissionSet#hasPermission
        try {
            Method permissionsMethod = stackClass.getMethod("permissions");
            Object permissionSet = permissionsMethod.invoke(commandSourceStack);
            if (permissionSet != null) {
                // 尝试 Permissions.COMMANDS_GAMEMASTER（对应 op level >= 2）
                Class<?> permissionsClass = Class.forName("net.minecraft.server.permissions.Permissions");
                Field gamemasterField = permissionsClass.getField("COMMANDS_GAMEMASTER");
                Object gamemasterPerm = gamemasterField.get(null);
                for (Method m : permissionSet.getClass().getMethods()) {
                    if (m.getName().equals("hasPermission")
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isInstance(gamemasterPerm)) {
                        Object allowed = m.invoke(permissionSet, gamemasterPerm);
                        if (allowed instanceof Boolean bool) {
                            return bool;
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // 未知权限模型，安全默认拒绝非控制台调用
        }
        return false;
    }

    private static Constructor<?> selectCommandSourceConstructor(Class<?> stackClass, Class<?> commandSourceClass) {
        Constructor<?> fallback = null;
        for (Constructor<?> ctor : stackClass.getDeclaredConstructors()) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length == 0 || !params[0].equals(commandSourceClass)) {
                continue;
            }
            if (Modifier.isPublic(ctor.getModifiers()) && params.length == 9) {
                return ctor;
            }
            if (fallback == null || params.length < fallback.getParameterCount()) {
                fallback = ctor;
            }
        }
        return fallback;
    }

    private static List<Field> collectInstanceFields(Class<?> clazz) {
        List<Field> fields = new ArrayList<>();
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    fields.add(field);
                }
            }
            current = current.getSuperclass();
        }
        return fields;
    }

    private static int findMatchingField(List<Field> fields, boolean[] used, Class<?> expected) {
        // 精确类型匹配优先
        for (int i = 0; i < fields.size(); i++) {
            if (!used[i] && fields.get(i).getType().equals(expected)) {
                return i;
            }
        }
        // 子类型可赋值匹配次之
        for (int i = 0; i < fields.size(); i++) {
            if (!used[i] && expected.isAssignableFrom(fields.get(i).getType())) {
                return i;
            }
        }
        return -1;
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == char.class) {
            return '\0';
        }
        return null;
    }

    private static MethodHandle resolveFabricPermissionsHandle(Class<?> sourceStackClass) {
        if (fabricPermissionsProbed) {
            return fabricPermissionsCheckHandle;
        }
        synchronized (ReflectiveCompat.class) {
            if (fabricPermissionsProbed) {
                return fabricPermissionsCheckHandle;
            }
            MethodHandle resolved = null;
            try {
                Class<?> permsClass = Class.forName(FABRIC_PERMISSIONS_CLASS);
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                // 优先精确匹配 CommandSourceStack；若存在父类（如 SharedSuggestionProvider）则回退遍历
                try {
                    resolved = lookup.findStatic(
                            permsClass,
                            "check",
                            MethodType.methodType(boolean.class, sourceStackClass, String.class, int.class));
                } catch (NoSuchMethodException ignored) {
                    for (Method m : permsClass.getMethods()) {
                        if (m.getName().equals("check")
                                && Modifier.isStatic(m.getModifiers())
                                && m.getReturnType() == boolean.class
                                && m.getParameterCount() == 3
                                && m.getParameterTypes()[0].isAssignableFrom(sourceStackClass)
                                && m.getParameterTypes()[1] == String.class
                                && m.getParameterTypes()[2] == int.class) {
                            resolved = lookup.unreflect(m);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {
                resolved = null;
            }
            fabricPermissionsCheckHandle = resolved;
            fabricPermissionsProbed = true;
            return resolved;
        }
    }
}
