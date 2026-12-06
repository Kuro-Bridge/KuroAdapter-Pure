// SLF4J → KbLogger 适配（Fabric 与 NeoForge 服务端运行期均自带 SLF4J）
package com.kurobridge.pure.mod.common;

import com.kurobridge.pure.core.server.KbLogger;
import java.util.Objects;
import org.slf4j.Logger;

/** 将 {@code :core} 的 {@link KbLogger} 桥接到模组端通用的 SLF4J {@link Logger}。 */
public final class Slf4jKbLogger implements KbLogger {

    private final Logger delegate;

    public Slf4jKbLogger(Logger delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public void debug(String message) {
        delegate.debug(message);
    }

    @Override
    public void info(String message) {
        delegate.info(message);
    }

    @Override
    public void warn(String message) {
        delegate.warn(message);
    }

    @Override
    public void error(String message, Throwable error) {
        if (error == null) {
            delegate.error(message);
        } else {
            delegate.error(message, error);
        }
    }
}
