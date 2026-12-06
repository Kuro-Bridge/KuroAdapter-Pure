// 模组端家族根构建配置（骨架）
// 后续接入 Loom / ModDevGradle / Stonecutter 时在此与各子模块配置，不影响根仓插件端构建。

plugins {
    java
    id("com.diffplug.spotless") version "7.0.2" apply false
}

allprojects {
    group = "com.kurobridge"
    version = "1.0.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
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

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat("2.71.0")
            target("src/**/*.java")
        }
    }
}

tasks.jar { enabled = false }
