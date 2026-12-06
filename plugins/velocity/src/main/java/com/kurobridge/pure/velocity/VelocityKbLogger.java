// KbLogger 的 Velocity 实现：桥接 SLF4J Logger
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.server.KbLogger;
import org.slf4j.Logger;

final class VelocityKbLogger implements KbLogger {

    private final Logger slf4j;

    VelocityKbLogger(Logger slf4j) {
        this.slf4j = slf4j;
    }

    @Override
    public void debug(String message) {
        slf4j.debug(message);
    }

    @Override
    public void info(String message) {
        slf4j.info(message);
    }

    @Override
    public void warn(String message) {
        slf4j.warn(message);
    }

    @Override
    public void error(String message, Throwable error) {
        slf4j.error(message, error);
    }
}
