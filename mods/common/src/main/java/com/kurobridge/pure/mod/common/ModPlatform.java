// 模组平台适配接口：由各 Loader 档位实现，供 ModBridge 复用 :core 生命周期与业务闭环
package com.kurobridge.pure.mod.common;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import com.kurobridge.pure.core.server.KbLogger;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * 模组平台最小抽象（Fabric / NeoForge 各自实现）。
 *
 * <p>只暴露平台相关能力（配置目录、主线程投递、全服纯文本广播、在线玩家 UUID、控制台命令执行），
 * 其余协议/配置/热载/TPS/状态快照均在 {@link ModBridge} 与 {@code :core} 完成。
 */
public interface ModPlatform {

    /** 配置文件所在目录（{@code <服务器根>/config/kurobridge-pure}）。 */
    Path configDirectory();

    /** 当前模组版本号（上报给 {@code hello_ack}）。 */
    String modVersion();

    /** 日志输出桥接（一般由 {@link Slf4jKbLogger} 提供）。 */
    KbLogger logger();

    /** 将任务投递到服务端主线程执行（{@code MinecraftServer#execute}）。 */
    void runOnMainThread(Runnable task);

    /** 在服务端主线程向全体在线玩家广播一条纯文本系统消息。 */
    void broadcastPlainText(String message);

    /** 读取当前在线玩家的 UUID 列表（主线程调用）。 */
    List<UUID> onlinePlayerUuids();

    /** 在服务端主线程以控制台身份派发命令，捕获命令输出行并返回回执。 */
    CommandResultBody executeConsoleCommand(String command);
}
