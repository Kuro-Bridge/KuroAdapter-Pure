// 长命令输出自动分段器：短输出单帧原样直发，超阈值按行/字符切分并附带 chunkIndex/totalChunks/isFinal
package com.kurobridge.pure.core.server;

import com.kurobridge.pure.core.protocol.message.CommandResultBody;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 将超长 {@link CommandResultBody} 按字符阈值切分为多帧分段响应：
 *
 * <ul>
 *   <li>错误结果、已分段结果、空输出、阈值 {@code <= 0}、或总字符数（按 {@code \n} 拼接计）{@code <= threshold}：
 *       原样单帧返回（不附带 {@code chunkIndex}/{@code totalChunks}/{@code isFinal}，保持完全向后兼容）；
 *   <li>超过阈值：优先按行切分，单行超阈值时按字符（避开 UTF-16 代理对撕裂）切片，产出 {@code N} 帧
 *       {@code chunkIndex = 0..N-1}、{@code totalChunks = N}、{@code isFinal = (i == N - 1)}。
 * </ul>
 */
public final class CommandOutputChunker {

    private CommandOutputChunker() {}

    /** 按字符阈值切分命令结果；未超阈值时返回仅含原体的单元素列表。 */
    public static List<CommandResultBody> chunkIfNeeded(CommandResultBody body, int threshold) {
        if (body == null
                || !body.ok()
                || body.isChunked()
                || threshold <= 0
                || body.output() == null
                || body.output().isEmpty()) {
            return Collections.singletonList(body);
        }
        List<String> lines = body.output();
        if (renderedLength(lines) <= threshold) {
            return Collections.singletonList(body);
        }

        List<List<String>> buckets = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int currentLen = 0;

        for (String rawLine : lines) {
            String line = rawLine == null ? "" : rawLine;
            if (line.length() > threshold) {
                if (!current.isEmpty()) {
                    buckets.add(current);
                    current = new ArrayList<>();
                    currentLen = 0;
                }
                for (String slice : splitLongLine(line, threshold)) {
                    buckets.add(Collections.singletonList(slice));
                }
                continue;
            }
            int additional = current.isEmpty() ? line.length() : line.length() + 1;
            if (!current.isEmpty() && currentLen + additional > threshold) {
                buckets.add(current);
                current = new ArrayList<>();
                currentLen = 0;
                additional = line.length();
            }
            current.add(line);
            currentLen += additional;
        }
        if (!current.isEmpty()) {
            buckets.add(current);
        }

        if (buckets.size() <= 1) {
            return Collections.singletonList(body);
        }

        int total = buckets.size();
        List<CommandResultBody> chunks = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            chunks.add(CommandResultBody.successChunk(
                    Collections.unmodifiableList(buckets.get(i)), i, total, i == total - 1));
        }
        return Collections.unmodifiableList(chunks);
    }

    private static long renderedLength(List<String> lines) {
        long total = 0L;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line != null) {
                total += line.length();
            }
            if (i > 0) {
                total += 1L;
            }
        }
        return total;
    }

    private static List<String> splitLongLine(String line, int maxChars) {
        List<String> slices = new ArrayList<>();
        int offset = 0;
        int length = line.length();
        while (offset < length) {
            int end = Math.min(offset + maxChars, length);
            if (end < length && Character.isHighSurrogate(line.charAt(end - 1)) && end - offset > 1) {
                end -= 1; // 避免将代理对（emoji 等非 BMP 字符）拦腰截断
            }
            slices.add(line.substring(offset, end));
            offset = end;
        }
        return slices;
    }
}
