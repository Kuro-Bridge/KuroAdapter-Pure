// 模组端家族根构建配置
// 独立于根仓插件线：在此集中配置工具链、编译门禁（-Xlint:all -Werror / UTF-8）与 Spotless。

plugins {
    java
    id("com.diffplug.spotless") version "7.0.2" apply false
    id("com.gradleup.shadow") version "9.0.0" apply false
    id("net.fabricmc.fabric-loom-remap") version "1.18.4" apply false
    id("net.fabricmc.fabric-loom") version "1.18.4" apply false
    id("net.neoforged.moddev") version "2.0.149" apply false
}

allprojects {
    group = "com.kurobridge"
    version = "1.0.0"

    repositories {
        mavenCentral()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
    }
}

subprojects {
    if (childProjects.isNotEmpty()) return@subprojects

    apply(plugin = "java")
    apply(plugin = "com.diffplug.spotless")

    java {
        toolchain {
            languageVersion = JavaLanguageVersion.of(25)
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release = 21
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat("2.71.0")
            target("src/**/*.java")
        }
    }
}

tasks.jar { enabled = false }
