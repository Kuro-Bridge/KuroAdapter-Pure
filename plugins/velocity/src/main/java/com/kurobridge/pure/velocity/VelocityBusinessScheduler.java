// BusinessScheduler 的 Velocity 实现：投递至 Velocity 调度线程池，避免阻塞 WS I/O 线程
package com.kurobridge.pure.velocity;

import com.kurobridge.pure.core.server.BusinessScheduler;
import com.velocitypowered.api.proxy.ProxyServer;
import org.slf4j.Logger;

final class VelocityBusinessScheduler implements BusinessScheduler {

    private final Object plugin;
    private final ProxyServer proxy;
    private final Logger logger;

    VelocityBusinessScheduler(Object plugin, ProxyServer proxy, Logger logger) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.logger = logger;
    }

    @Override
    public void dispatch(Runnable task) {
        try {
            proxy.getScheduler().buildTask(plugin, task).schedule();
        } catch (RuntimeException schedulingFailed) {
            logger.warn("调度业务回调到 Velocity 任务池失败，丢弃", schedulingFailed);
        }
    }
}
