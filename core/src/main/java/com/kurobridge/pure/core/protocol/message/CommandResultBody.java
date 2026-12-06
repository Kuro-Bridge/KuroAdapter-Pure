// command_result 响应体（ok 体 output 可缺省 = 无输出；error 体 error 非空 + 可选 code）
package com.kurobridge.pure.core.protocol.message;

import java.util.List;
import java.util.Objects;

/** 命令执行结果 body（工厂方法命名 success/failure，避免与组件访问器 ok() 撞名；支持长输出分段元信息与可选错误码）。 */
public final class CommandResultBody {

    private final boolean ok;
    private final List<String> output;
    private final String error;
    private final String code;
    private final Integer chunkIndex;
    private final Integer totalChunks;
    private final Boolean isFinal;

    public CommandResultBody(boolean ok, List<String> output, String error) {
        this(ok, output, error, null, null, null, null);
    }

    public CommandResultBody(
            boolean ok, List<String> output, String error, Integer chunkIndex, Integer totalChunks, Boolean isFinal) {
        this(ok, output, error, null, chunkIndex, totalChunks, isFinal);
    }

    public CommandResultBody(
            boolean ok,
            List<String> output,
            String error,
            String code,
            Integer chunkIndex,
            Integer totalChunks,
            Boolean isFinal) {
        this.ok = ok;
        this.output = output;
        this.error = error;
        this.code = code;
        this.chunkIndex = chunkIndex;
        this.totalChunks = totalChunks;
        this.isFinal = isFinal;
    }

    public static CommandResultBody success(List<String> output) {
        return new CommandResultBody(true, output, null);
    }

    public static CommandResultBody success() {
        return success(null);
    }

    public static CommandResultBody successChunk(
            List<String> output, int chunkIndex, Integer totalChunks, boolean isFinal) {
        return new CommandResultBody(true, output, null, null, chunkIndex, totalChunks, isFinal);
    }

    public static CommandResultBody failure(String error) {
        return new CommandResultBody(false, null, error, null, null, null, null);
    }

    public static CommandResultBody failure(String error, String code) {
        return new CommandResultBody(false, null, error, code, null, null, null);
    }

    public boolean ok() {
        return ok;
    }

    public List<String> output() {
        return output;
    }

    public String error() {
        return error;
    }

    public String code() {
        return code;
    }

    public Integer chunkIndex() {
        return chunkIndex;
    }

    public Integer totalChunks() {
        return totalChunks;
    }

    public Boolean isFinal() {
        return isFinal;
    }

    public boolean isChunked() {
        return chunkIndex != null || isFinal != null || totalChunks != null;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof CommandResultBody)) {
            return false;
        }
        CommandResultBody other = (CommandResultBody) obj;
        return ok == other.ok
                && Objects.equals(output, other.output)
                && Objects.equals(error, other.error)
                && Objects.equals(code, other.code)
                && Objects.equals(chunkIndex, other.chunkIndex)
                && Objects.equals(totalChunks, other.totalChunks)
                && Objects.equals(isFinal, other.isFinal);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ok, output, error, code, chunkIndex, totalChunks, isFinal);
    }

    @Override
    public String toString() {
        return "CommandResultBody[ok=" + ok + ", output=" + output + ", error=" + error + ", code=" + code
                + ", chunkIndex=" + chunkIndex + ", totalChunks=" + totalChunks + ", isFinal=" + isFinal + "]";
    }
}
