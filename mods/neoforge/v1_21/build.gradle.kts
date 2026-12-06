// :neoforge:v1_21 —— NeoForge 档位 1（MC 1.21.1 ~ 1.21.11 通用包）
// 接入 net.neoforged.moddev（MC 1.21.1 / NeoForge 21.1.268，--release 21），
// 经 Shadow 重定位第三方依赖（Jackson / Java-WebSocket）并排除 slf4j-api，产出可分发 Mod JAR。

plugins {
    id("net.neoforged.moddev")
    id("com.gradleup.shadow")
}

val bundle: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

configurations.named("implementation") {
    extendsFrom(bundle)
}

neoForge {
    version = "21.1.268"
}

tasks.named<JavaCompile>("compileJava") {
    options.release = 21
    options.compilerArgs.add("-Xlint:-options")
}

dependencies {
    bundle(project(":common"))
    bundle("com.kurobridge:core")
}

tasks.named<ProcessResources>("processResources") {
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand("version" to modVersion)
    }
}

tasks.jar {
    archiveClassifier.set("thin")
}

tasks.shadowJar {
    configurations = listOf(bundle)
    archiveFileName.set("kuroadapter-pure-neoforge-1.21-${project.version}.jar")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    mergeServiceFiles()

    relocate("com.fasterxml.jackson", "com.kurobridge.pure.libs.jackson")
    relocate("org.java_websocket", "com.kurobridge.pure.libs.websocket")

    dependencies {
        exclude(dependency("org.slf4j:slf4j-api"))
    }
}

tasks.named("assemble") {
    dependsOn(tasks.shadowJar)
}
