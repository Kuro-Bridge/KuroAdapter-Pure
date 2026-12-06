// hello 请求体（对端注册；token/client/capabilities 可选）
package com.kurobridge.pure.core.protocol.message;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** hello body：peerId/platform/version/protocolVersion 必填非空，token/client/capabilities 可选。 */
public final class HelloBody {

    private final String peerId;
    private final String platform;
    private final String version;
    private final String protocolVersion;
    private final String token;
    private final String client;
    private final List<String> capabilities;

    public HelloBody(
            String peerId, String platform, String version, String protocolVersion, String token, String client) {
        this(peerId, platform, version, protocolVersion, token, client, null);
    }

    public HelloBody(
            String peerId,
            String platform,
            String version,
            String protocolVersion,
            String token,
            String client,
            List<String> capabilities) {
        this.peerId = peerId;
        this.platform = platform;
        this.version = version;
        this.protocolVersion = protocolVersion;
        this.token = token;
        this.client = client;
        this.capabilities = capabilities == null ? null : Collections.unmodifiableList(new ArrayList<>(capabilities));
    }

    public String peerId() {
        return peerId;
    }

    public String platform() {
        return platform;
    }

    public String version() {
        return version;
    }

    public String protocolVersion() {
        return protocolVersion;
    }

    public String token() {
        return token;
    }

    public String client() {
        return client;
    }

    public List<String> capabilities() {
        return capabilities;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof HelloBody)) {
            return false;
        }
        HelloBody other = (HelloBody) obj;
        return Objects.equals(peerId, other.peerId)
                && Objects.equals(platform, other.platform)
                && Objects.equals(version, other.version)
                && Objects.equals(protocolVersion, other.protocolVersion)
                && Objects.equals(token, other.token)
                && Objects.equals(client, other.client)
                && Objects.equals(capabilities, other.capabilities);
    }

    @Override
    public int hashCode() {
        return Objects.hash(peerId, platform, version, protocolVersion, token, client, capabilities);
    }

    @Override
    public String toString() {
        return "HelloBody[peerId=" + peerId + ", platform=" + platform + ", version=" + version + ", protocolVersion="
                + protocolVersion + ", token=" + token + ", client=" + client + ", capabilities=" + capabilities + "]";
    }
}
