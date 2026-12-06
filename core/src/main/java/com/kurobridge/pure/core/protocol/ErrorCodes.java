// 初始标准错误码常量——人工同步副本，SSOT 在 Protocol src/frame.ts (ERROR_CODES)
package com.kurobridge.pure.core.protocol;

/**
 * kurobridge-ws 1.0.0 结构化错误码（非封闭集合，格式须匹配 {@code ^[A-Z][A-Z0-9_]*$}）。
 */
public final class ErrorCodes {

    public static final String PROTOCOL_VERSION_MISMATCH = "PROTOCOL_VERSION_MISMATCH";
    public static final String AUTH_FAILED = "AUTH_FAILED";
    public static final String UNKNOWN_FRAME_TYPE = "UNKNOWN_FRAME_TYPE";
    public static final String INVALID_PARAMS = "INVALID_PARAMS";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String TIMEOUT = "TIMEOUT";
    public static final String UNAVAILABLE = "UNAVAILABLE";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private ErrorCodes() {}
}
