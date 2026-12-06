// 协议元信息常量——注意：本文件是【人工同步的硬编码副本】，SSOT 在姊妹仓 Protocol
// 的 src/meta.ts（协议 bump 时须同批更新本副本并重新 pin fixtures）
package com.kurobridge.pure.core.protocol;

import java.util.Collections;
import java.util.List;

/** kurobridge-ws 协议常量（v1.0.0：对齐 @kuro-bridge/protocol@1.0.0）。 */
public final class ProtocolVersions {

    /** 语义化协议版本（hello 期按主版本兼容区间协商）。 */
    public static final String PROTOCOL_VERSION = "1.0.0";

    /** WS 子协议（大版本；升级握手缺失/不符即拒绝，不进协议层）。 */
    public static final String WS_SUBPROTOCOL = "kurobridge-ws.v1";

    /** 已知握手能力：支持 command_result 长输出按同 id 分段流式回传。 */
    public static final String CAPABILITY_COMMAND_STREAMING = "command_streaming";

    /** 本服务端声明支持的可选能力集合（与对端 hello.capabilities 做交集协商）。 */
    public static final List<String> SERVER_CAPABILITIES = Collections.singletonList(CAPABILITY_COMMAND_STREAMING);

    private ProtocolVersions() {}
}
