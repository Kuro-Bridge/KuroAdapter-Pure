// BindingStore 配置驱动实现：PureConfig.channels 支撑 + 整表替换通知位（热重载用）
package com.kurobridge.pure.core.business;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 绑定表真实现（SSOT = 服主配置 channels；本阶段构造注入，变更来源是未来的热重载）。
 *
 * 线程：channels 为 volatile（替换可能在主线程外触发）；监听 CopyOnWriteArrayList，
 * 通知在替换线程上同步执行（监听方自行保证轻量——只做出帧广播）。
 */
public final class ConfigBindingStore implements BindingStore {

    private volatile List<String> channels;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public ConfigBindingStore(List<String> channels) {
        this.channels = Collections.unmodifiableList(new ArrayList<>(channels));
    }

    @Override
    public List<String> boundChannels() {
        return channels;
    }

    @Override
    public boolean isBound(String channel) {
        return channels.contains(channel);
    }

    @Override
    public void addChangeListener(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * 整表替换：集合语义变化时通知全部监听并返回 true（忽略纯顺序变化，对齐主仓
     * BindingTable.replace 的「变化才推」语义）；相同集合替换仅更新快照并返回 false。
     */
    public boolean replace(List<String> next) {
        List<String> candidate = Collections.unmodifiableList(new ArrayList<>(next));
        if (new HashSet<>(candidate).equals(new HashSet<>(channels))) {
            channels = candidate;
            return false;
        }
        channels = candidate;
        for (Runnable listener : listeners) {
            listener.run();
        }
        return true;
    }
}
