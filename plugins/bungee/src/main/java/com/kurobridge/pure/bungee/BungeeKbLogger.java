// KbLogger 的 BungeeCord 实现：桥接 JUL Logger
package com.kurobridge.pure.bungee;

import com.kurobridge.pure.core.server.KbLogger;
import java.util.logging.Level;
import java.util.logging.Logger;

final class BungeeKbLogger implements KbLogger {

    private final Logger jul;

    BungeeKbLogger(Logger jul) {
        this.jul = jul;
    }

    @Override
    public void debug(String message) {
        jul.fine(message);
    }

    @Override
    public void info(String message) {
        jul.info(message);
    }

    @Override
    public void warn(String message) {
        jul.warning(message);
    }

    @Override
    public void error(String message, Throwable error) {
        jul.log(Level.SEVERE, message, error);
    }
}
