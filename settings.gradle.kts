// PureJE（KuroAdapter-Pure）多模块工程（root）
// :core —— 协议层 + 业务骨架（零平台 API，可独立测试）
// :plugins —— 插件端家族（bukkit / bungee / velocity，由 :plugins 聚合打单包）
// mods/ —— 模组端家族（独立 Composite Build，通过 includeBuild("..") 消费 :core，不纳入根构建图）
rootProject.name = "kuroadapter-pure"

include(
    "core",
    "plugins:bukkit",
    "plugins:bungee",
    "plugins:velocity",
)
