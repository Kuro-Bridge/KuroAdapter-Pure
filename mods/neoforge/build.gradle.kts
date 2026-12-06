// :neoforge —— NeoForge 适配薄壳（骨架预留）
// 职责：NeoForge Mod 入口、事件总线挂接（聊天/进退服/死亡/启停）与命令注册；
// 复用 :common 与根仓 com.kurobridge:core。

dependencies {
    implementation(project(":common"))
    implementation("com.kurobridge:core")
}
