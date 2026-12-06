// :common —— 模组端跨 Loader 公共抽象层（零 MC/Loader 编译依赖，Java 17 基线）
// 职责：封装 BridgeRuntime 生命周期、1 分钟 TPS 采样、进退服 status 快照、§ 色码剥离、
// 命令输出收集、SLF4J→KbLogger 适配与跨版本反射 Compat（供 Fabric / NeoForge 全档位复用）。

tasks.named<JavaCompile>("compileJava") {
    options.release = 17
    options.compilerArgs.add("-Xlint:-options")
}

dependencies {
    implementation("com.kurobridge:core")
    compileOnly("org.slf4j:slf4j-api:2.0.16")

    testImplementation("org.slf4j:slf4j-api:2.0.16")
    testImplementation(platform("org.junit:junit-bom:5.11.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
