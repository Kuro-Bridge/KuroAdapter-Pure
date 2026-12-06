// hello_ack 响应体（ok 体携带服务端身份、绑定快照与协商能力；error 体携带 error 与可选 code）
package com.kurobridge.pure.core.protocol.message;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** 握手结果 body（服务端身份信息并入 body；1.0.0 失败体统一使用 errorBodySchema）。 */
public interface HelloAckBody {

    /** ok 体：serverId/version 非空、protocolVersion 三元组、channelBindings 完整快照、capabilities 可选。 */
    final class Ok implements HelloAckBody {

        private final String serverId;
        private final String version;
        private final String protocolVersion;
        private final List<String> channelBindings;
        private final List<String> capabilities;

        public Ok(String serverId, String version, String protocolVersion, List<String> channelBindings) {
            this(serverId, version, protocolVersion, channelBindings, null);
        }

        public Ok(
                String serverId,
                String version,
                String protocolVersion,
                List<String> channelBindings,
                List<String> capabilities) {
            this.serverId = serverId;
            this.version = version;
            this.protocolVersion = protocolVersion;
            this.channelBindings = channelBindings;
            this.capabilities =
                    capabilities == null ? null : Collections.unmodifiableList(new ArrayList<>(capabilities));
        }

        public String serverId() {
            return serverId;
        }

        public String version() {
            return version;
        }

        public String protocolVersion() {
            return protocolVersion;
        }

        public List<String> channelBindings() {
            return channelBindings;
        }

        public List<String> capabilities() {
            return capabilities;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof Ok)) {
                return false;
            }
            Ok other = (Ok) obj;
            return Objects.equals(serverId, other.serverId)
                    && Objects.equals(version, other.version)
                    && Objects.equals(protocolVersion, other.protocolVersion)
                    && Objects.equals(channelBindings, other.channelBindings)
                    && Objects.equals(capabilities, other.capabilities);
        }

        @Override
        public int hashCode() {
            return Objects.hash(serverId, version, protocolVersion, channelBindings, capabilities);
        }

        @Override
        public String toString() {
            return "Ok[serverId=" + serverId + ", version=" + version + ", protocolVersion=" + protocolVersion
                    + ", channelBindings=" + channelBindings + ", capabilities=" + capabilities + "]";
        }
    }

    /** error 体：error 非空，code 可选（UPPER_SNAKE_CASE），配 close 1002/1008。 */
    final class Error implements HelloAckBody {

        private final String error;
        private final String code;

        public Error(String error) {
            this(error, null);
        }

        public Error(String error, String code) {
            this.error = error;
            this.code = code;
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
            if (!(obj instanceof Error)) {
                return false;
            }
            Error other = (Error) obj;
            return Objects.equals(error, other.error) && Objects.equals(code, other.code);
        }

        @Override
        public int hashCode() {
            return Objects.hash(error, code);
        }

        @Override
        public String toString() {
            return "Error[error=" + error + ", code=" + code + "]";
        }
    }
}
