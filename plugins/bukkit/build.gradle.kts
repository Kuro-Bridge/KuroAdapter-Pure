// :plugins:bukkit —— Bukkit 系服务端适配薄壳（Paper / Purpur / Leaves / Spigot / CraftBukkit / Folia）
// 依赖 :core（协议层 + 业务骨架）+ Paper API（compileOnly）
// 最终可分发 fat JAR 由 :plugins:universal 统一聚合打包

// Java 8 字节码基线（对齐主仓 ADR-038 universal 兼容），同 :core：只约束 main 源集，
// --release 8 是 Java 9+ SE API 误用的机器门禁。
// 消费端 JVM 版本声明为 21 的原因：paper-api 1.21.4 元数据带 TARGET_JVM_VERSION 21，
// 与本模块 release 8 的编译目标不一致，须显式对齐元数据否则选择器直接拒绝解析。
import org.gradle.api.attributes.java.TargetJvmVersion

tasks.named<JavaCompile>("compileJava") {
    options.release = 8
    // -Xlint:-options 压制 JDK 25 的「源/目标 8 已过时」提示；-Xlint:-classfile 压制
    // release-8 类文件模型读 1.21.4 paper-api jar（@Deprecated(since=/forRemoval=) 为
    // Java 9+ 元素）的固有噪音——两者均非源码问题，-Werror 之外的真实门禁保留
    options.compilerArgs.addAll(listOf("-Xlint:-options", "-Xlint:-classfile"))
}

configurations.named("compileClasspath") {
    attributes {
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 21)
    }
}

dependencies {
    implementation(project(":core"))
    compileOnly(libs.paper.api)
    // :core 的 Java-WebSocket 是 implementation 不传递到本模块编译类路径，而 PureWsServer
    // extends WebSocketServer（公开类型的父类须可见）——显式声明同版本（版本目录单一 pin）；运行期经 :core
    // 传递进 runtimeClasspath（:plugins:universal shadowJar 照常打入 fat JAR，不重复）
    compileOnly(libs.java.websocket)
    // vanilla 命令输出捕获（PaperCommandDispatcher 的 vanilla 回退路径）：仅编译期需要，
    // 运行期由 Paper/Spigot 服务端自带 log4j-core 提供
    compileOnly(libs.log4j.core)
}

tasks.processResources {
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}
