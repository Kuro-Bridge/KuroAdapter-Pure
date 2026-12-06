// :fabric —— Fabric Loader 适配薄壳（骨架预留）
// 职责：Fabric Mod 入口、Fabric API 事件注册（聊天/进退服/死亡/启停）与命令注册；
// 复用 :common 与根仓 com.kurobridge:core。

dependencies {
    implementation(project(":common"))
    implementation("com.kurobridge:core")
}
