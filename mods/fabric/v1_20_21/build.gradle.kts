// :fabric:v1_20_21 —— Fabric 档位 1（Intermediary 混淆时代，1.20.1 ~ 1.21.11 通用包）
// 以 MC 1.21.1 + 官方 Mojmap 编译（--release 17 兼容 1.20.1~1.20.4 Java 17 与 1.20.5+ Java 21），
// 经 Shadow 重定位第三方依赖（Jackson / Java-WebSocket）并排除 slf4j-api 后，由 Loom remapJar 重映射至 Intermediary。

plugins {
    id("net.fabricmc.fabric-loom-remap")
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
    options.release = 17
    options.compilerArgs.add("-Xlint:-options")
}

dependencies {
    minecraft("com.mojang:minecraft:1.21.1")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:0.16.14")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.116.19+1.21.1")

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

tasks.shadowJar {
    configurations = listOf(bundle)
    archiveClassifier.set("dev-shadow")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    mergeServiceFiles()

    relocate("com.fasterxml.jackson", "com.kurobridge.pure.libs.jackson")
    relocate("org.java_websocket", "com.kurobridge.pure.libs.websocket")

    dependencies {
        exclude(dependency("org.slf4j:slf4j-api"))
    }
}

tasks.remapJar {
    dependsOn(tasks.shadowJar)
    inputFile.set(tasks.shadowJar.flatMap { it.archiveFile })
    archiveFileName.set("kuroadapter-pure-fabric-1.20-1.21-${project.version}.jar")
    archiveClassifier.set("")
}
