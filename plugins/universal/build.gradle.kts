// :plugins:universal —— 插件端超级 Universal 聚合模块
// 将 :core 与全部插件端适配模块（bukkit / bungee / velocity）打成单一可分发 fat JAR，
// 并对第三方运行时依赖做 relocation，避免与服务端或其他插件发生类路径冲突。

plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":plugins:bukkit"))
    implementation(project(":plugins:bungee"))
    implementation(project(":plugins:velocity"))
}

// 产物唯一化：fat JAR 是插件端唯一可装产物——禁用默认空壳 jar，并挂入 assemble 以便 build/CI 一并校验打包
tasks.jar { enabled = false }
tasks.named("assemble") { dependsOn(tasks.shadowJar) }

tasks.shadowJar {
    archiveFileName.set("kuroadapter-pure-plugins-${project.version}.jar")
    archiveClassifier.set("")
    // Jackson 三件各带 META-INF/LICENSE/NOTICE，重复 zip 条目会被 Paper 1.20.5+ 的
    // PluginRemapper 拒绝——EXCLUDE 保首个，条目唯一
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    mergeServiceFiles()

    // 第三方库重定位：彻底隔离 Jackson 与 Java-WebSocket，杜绝多插件/老服类路径冲突
    relocate("com.fasterxml.jackson", "com.kurobridge.pure.libs.jackson")
    relocate("org.java_websocket", "com.kurobridge.pure.libs.websocket")

    manifest {
        attributes(
            "Implementation-Title" to "KuroAdapter-Pure-Plugins",
            "Implementation-Version" to project.version,
        )
    }

    // slf4j-api 是 Java-WebSocket 的传递依赖：各插件端服务端运行期自带，不打进 fat JAR
    dependencies {
        exclude(dependency("org.slf4j:slf4j-api"))
    }
}
