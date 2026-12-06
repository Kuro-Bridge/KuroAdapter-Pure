// 通用控制台命令输出收集器：剥离 § 色码、按行切分，产出 CommandResultBody.output
package com.kurobridge.pure.mod.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 收集单次控制台命令执行期间产生的输出文本行。
 *
 * <p>线程模型：每个命令执行实例独享一份收集器，由服务端主线程同步写入后读取快照。
 */
public final class CommandOutputCollector {

    private final List<String> lines = new ArrayList<>();

    /** 接收一条原始输出文本（可能包含换行符与 {@code §} 色码）。 */
    public void accept(String rawMessage) {
        if (rawMessage == null) {
            return;
        }
        String cleaned = TextFormat.stripLegacyColors(rawMessage);
        String[] parts = cleaned.split("\\r?\\n", -1);
        for (String part : parts) {
            if (!part.isEmpty()) {
                lines.add(part);
            }
        }
    }

    /** 返回已收集输出行的不可变快照。 */
    public List<String> lines() {
        return Collections.unmodifiableList(new ArrayList<>(lines));
    }
}
