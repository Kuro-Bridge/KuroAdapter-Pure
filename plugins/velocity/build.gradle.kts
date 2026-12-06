// :plugins:velocity —— Velocity 3.x 代理端适配薄壳
// 职责：监听 Velocity 聊天/进退服/命令，复用 :core；零协议逻辑

tasks.named<JavaCompile>("compileJava") {
    // Velocity 3.x 要求 Java 17+；外层仅在 Velocity 环境才会加载本模块入口类
    options.release = 17
    options.compilerArgs.add("-Xlint:-classfile")
}

dependencies {
    implementation(project(":core"))
    compileOnly(libs.velocity.api)

    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation(libs.velocity.api)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    filesMatching("velocity-plugin.json") {
        expand("version" to project.version)
    }
}
