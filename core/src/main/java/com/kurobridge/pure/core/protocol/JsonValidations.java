// body 字段级校验助手（对齐 zod 各 schema 的字段约束；未知键一律忽略 = 剥离语义）
package com.kurobridge.pure.core.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class JsonValidations {

    private static final Pattern SEMVER_PATTERN = Pattern.compile("^\\d+\\.\\d+\\.\\d+$");
    private static final Pattern CAPABILITY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final Pattern ERROR_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]*$");
    private static final Pattern PLAYER_UUID_PATTERN = Pattern.compile("^[\\x21-\\x7E]{1,64}$");
    private static final int MAX_CAPABILITIES = 64;

    private JsonValidations() {}

    static JsonNode requireObject(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new FrameValidationException("body 必须是 JSON object");
        }
        return body;
    }

    static String requireNonEmptyString(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isTextual() || node.asText().isEmpty()) {
            throw new FrameValidationException(String.format("%s 必须是非空字符串", field));
        }
        return node.asText();
    }

    /** 必须存在且为字符串（允许空串：death.message——deathMessage 为 null 时空串兜底）。 */
    static String requireString(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isTextual()) {
            throw new FrameValidationException(String.format("%s 必须是字符串", field));
        }
        return node.asText();
    }

    /** 可选字符串：缺失返回 null；传 null 或非字符串 = 非法（z.string().optional()）。 */
    static String optionalString(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isTextual()) {
            throw new FrameValidationException(String.format("%s 必须是字符串", field));
        }
        return node.asText();
    }

    /** 可选非空字符串：缺失返回 null；传 null、非字符串或空串 = 非法（z.string().min(1).optional()）。 */
    static String optionalNonEmptyString(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isTextual() || node.asText().isEmpty()) {
            throw new FrameValidationException(String.format("%s 必须是非空字符串", field));
        }
        return node.asText();
    }

    /** 可选非负整数：缺失返回 null；传 null 或非 >=0 整数 = 非法（z.number().int().nonnegative().optional()）。 */
    static Long optionalNonNegativeLong(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isNumber() || !isIntegral(node) || node.doubleValue() < 0) {
            throw new FrameValidationException(String.format("%s 必须是 >=0 的整数", field));
        }
        return node.longValue();
    }

    /** 可选玩家唯一标识：1..64 位可打印非空白 ASCII（兼容 UUID / 无连字符 UUID / Floodgate UUID / 基岩 XUID）。 */
    static String optionalPlayerUuid(JsonNode body, String field) {
        String value = optionalNonEmptyString(body, field);
        if (value == null) {
            return null;
        }
        if (!PLAYER_UUID_PATTERN.matcher(value).matches()) {
            throw new FrameValidationException(String.format("%s 必须是 1..64 位可打印非空白 ASCII：%s", field, value));
        }
        return value;
    }

    /** 可选结构化错误码：UPPER_SNAKE_CASE（^[A-Z][A-Z0-9_]*$）。 */
    static String optionalErrorCode(JsonNode body, String field) {
        String value = optionalNonEmptyString(body, field);
        if (value == null) {
            return null;
        }
        if (!ERROR_CODE_PATTERN.matcher(value).matches()) {
            throw new FrameValidationException(String.format("%s 必须是 UPPER_SNAKE_CASE 错误码：%s", field, value));
        }
        return value;
    }

    /** 可选握手能力列表（snake_case，最多 64 项）。 */
    static List<String> optionalCapabilities(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isArray()) {
            throw new FrameValidationException(String.format("%s 必须是字符串数组", field));
        }
        if (node.size() > MAX_CAPABILITIES) {
            throw new FrameValidationException(String.format("%s 最多允许 %d 项", field, MAX_CAPABILITIES));
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual()
                    || !CAPABILITY_PATTERN.matcher(element.asText()).matches()) {
                throw new FrameValidationException(String.format("%s 的元素必须是 snake_case 字符串", field));
            }
            values.add(element.asText());
        }
        return values;
    }

    static String requireSemver(JsonNode body, String field) {
        String value = requireNonEmptyString(body, field);
        if (!SEMVER_PATTERN.matcher(value).matches()) {
            throw new FrameValidationException(String.format("%s 必须形如 主.次.补丁：%s", field, value));
        }
        return value;
    }

    /** 整数 >=0（zod z.number().int().nonnegative()；数学上整数的 1.0 合法、1.5 非法）。 */
    static long requireNonNegativeLong(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isNumber() || !isIntegral(node) || node.doubleValue() < 0) {
            throw new FrameValidationException(String.format("%s 必须是 >=0 的整数", field));
        }
        return node.longValue();
    }

    /**
     * 数值的数学整性判定（Jackson canConvertToLong 对浮点恒真，不可用）：
     * 整数节点直接合格；浮点节点须为有限且无小数部分（对齐 JS Number.isInteger）。
     */
    private static boolean isIntegral(JsonNode node) {
        if (node.isIntegralNumber()) {
            return true;
        }
        double value = node.doubleValue();
        return !Double.isInfinite(value) && value == Math.rint(value);
    }

    /** 数值 >=0（tps 等允许小数）。 */
    static double requireNonNegativeDouble(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isNumber() || node.doubleValue() < 0) {
            throw new FrameValidationException(String.format("%s 必须是 >=0 的数值", field));
        }
        return node.doubleValue();
    }

    static boolean requireBooleanFlag(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isBoolean()) {
            throw new FrameValidationException(String.format("%s 必须是布尔值", field));
        }
        return node.asBoolean();
    }

    /** 非空字符串数组（channelBindings 等，元素 min(1)）。 */
    static List<String> requireNonEmptyStringArray(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isArray()) {
            throw new FrameValidationException(String.format("%s 必须是字符串数组", field));
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual() || element.asText().isEmpty()) {
                throw new FrameValidationException(String.format("%s 的元素必须是非空字符串", field));
            }
            values.add(element.asText());
        }
        return values;
    }

    /** 可选非空字符串数组（status.players 等，元素 min(1)）。缺失返回 null；传 null 非法。 */
    static List<String> optionalNonEmptyStringArray(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isArray()) {
            throw new FrameValidationException(String.format("%s 必须是字符串数组", field));
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual() || element.asText().isEmpty()) {
                throw new FrameValidationException(String.format("%s 的元素必须是非空字符串", field));
            }
            values.add(element.asText());
        }
        return values;
    }

    /** 字符串数组（元素允许空串，command_result.output 用）。缺失返回 null；传 null 非法。 */
    static List<String> optionalStringArray(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isArray()) {
            throw new FrameValidationException(String.format("%s 必须是字符串数组", field));
        }
        List<String> values = new ArrayList<>(node.size());
        for (JsonNode element : node) {
            if (!element.isTextual()) {
                throw new FrameValidationException(String.format("%s 的元素必须是字符串", field));
            }
            values.add(element.asText());
        }
        return values;
    }

    /** body 子对象（command.source 等）。 */
    static JsonNode requireObjectField(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isObject()) {
            throw new FrameValidationException(String.format("%s 必须是 JSON object", field));
        }
        return node;
    }
}
