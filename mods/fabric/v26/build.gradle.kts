// :fabric:v26 —— Fabric 档位 2（去混淆时代，MC 26.1+ 原生 Mojmap 通用包）
// 使用无混淆版 net.fabricmc.fabric-loom，无 Intermediary remap；匹配 MC 26.x JDK 25 基线，
// 经 Shadow 重定位第三方依赖（Jackson / Java-WebSocket）并排除 slf4j-api，直接产出可分发 Mod JAR。

plugins {
    id("net.fabricmc.fabric-loom")
    id("com.gradleup.shadow")
}

val bundle: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

configurations.named("implementation") {
    extendsFrom(bundle)
}

tasks.named<JavaCompile>("compileJava") {
    options.release = 25
}

dependencies {
    minecraft("com.mojang:minecraft:26.1.2")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.155.4+26.1.2")

    bundle(project(":common"))
    bundle("com.kurobridge:core")
    compileOnly("org.slf4j:slf4j-api:2.0.16")
}

tasks.named<ProcessResources>("processResources") {
    val modVersion = project.version.toString()
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion)
    }
}

tasks.jar {
    archiveClassifier.set("thin")
}

tasks.shadowJar {
    configurations = listOf(bundle)
    archiveFileName.set("kuroadapter-pure-fabric-26-${project.version}.jar")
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
