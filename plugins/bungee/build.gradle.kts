// :plugins:bungee —— BungeeCord / Waterfall 代理端适配薄壳
// 职责：监听代理端聊天/进退服/命令，复用 :core；零协议逻辑

tasks.named<JavaCompile>("compileJava") {
    options.release = 8
    options.compilerArgs.addAll(listOf("-Xlint:-options", "-Xlint:-classfile"))
}

dependencies {
    implementation(project(":core"))
    compileOnly(libs.bungeecord.api)
}

tasks.processResources {
    filesMatching("bungee.yml") {
        expand("version" to project.version)
    }
}
