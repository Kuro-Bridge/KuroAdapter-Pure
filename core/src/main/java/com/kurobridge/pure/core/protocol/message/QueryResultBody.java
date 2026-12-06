// query_result 响应体（1.0.0：ok 体携带 kind + data 判别联合体；error 体携带 error + 可选 code）
package com.kurobridge.pure.core.protocol.message;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/** 查询结果 body：ok 体携带 kind（status/bindings/players）与对应 data；error 体 error 非空 + 可选 code。 */
public final class QueryResultBody {

    private final boolean ok;
    private final String kind;
    private final JsonNode data;
    private final String error;
    private final String code;

    public QueryResultBody(boolean ok, String kind, JsonNode data, String error, String code) {
        this.ok = ok;
        this.kind = kind;
        this.data = data;
        this.error = error;
        this.code = code;
    }

    public static QueryResultBody success(String kind, JsonNode data) {
        return new QueryResultBody(true, kind, data, null, null);
    }

    public static QueryResultBody failure(String error) {
        return new QueryResultBody(false, null, null, error, null);
    }

    public static QueryResultBody failure(String error, String code) {
        return new QueryResultBody(false, null, null, error, code);
    }

    public boolean ok() {
        return ok;
    }

    public String kind() {
        return kind;
    }

    public JsonNode data() {
        return data;
    }

    public String error() {
        return error;
    }

    public String code() {
        return code;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof QueryResultBody)) {
            return false;
        }
        QueryResultBody other = (QueryResultBody) obj;
        return ok == other.ok
                && Objects.equals(kind, other.kind)
                && Objects.equals(data, other.data)
                && Objects.equals(error, other.error)
                && Objects.equals(code, other.code);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ok, kind, data, error, code);
    }

    @Override
    public String toString() {
        return "QueryResultBody[ok=" + ok + ", kind=" + kind + ", data=" + data + ", error=" + error + ", code=" + code
                + "]";
    }
}
