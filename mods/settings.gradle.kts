// PureJE 模组端家族独立子工程（Composite Build）
// 与根仓插件线解耦：根仓 ./gradlew build 不加载 Loom / ModDevGradle，保持插件线秒级构建；
// 本工程通过 includeBuild("..") 直接源码依赖根仓的 com.kurobridge:core。
pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "kuroadapter-pure-mods"

includeBuild("..")

include(
    "common",
    "fabric:v1_20_21",
    "fabric:v26",
    "neoforge:v1_21",
    "neoforge:v26",
)
