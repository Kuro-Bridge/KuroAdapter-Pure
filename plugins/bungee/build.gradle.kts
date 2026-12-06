// :plugins:bungee —— BungeeCord / Waterfall 代理端适配薄壳（骨架预留）
// 职责：监听代理端聊天/进退服/命令，复用 :core；零协议逻辑

tasks.named<JavaCompile>("compileJava") {
    options.release = 8
    options.compilerArgs.add("-Xlint:-options")
}

dependencies {
    implementation(project(":core"))
    // 后续接入：compileOnly(libs.bungeecord.api)
}
