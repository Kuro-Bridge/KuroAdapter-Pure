// :neoforge:v26 —— NeoForge 档位 2（MC 26.1+ 去混淆通用包）
// 接入 net.neoforged.moddev（MC 26.1.2 / NeoForge 26.1.2.130，匹配 26.x JDK 25 基线），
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
    version = "26.1.2.130"
}

tasks.named<JavaCompile>("compileJava") {
    options.release = 25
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
    archiveFileName.set("kuroadapter-pure-neoforge-26-${project.version}.jar")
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
