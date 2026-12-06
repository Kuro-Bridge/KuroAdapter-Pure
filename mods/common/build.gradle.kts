// :common —— 模组端跨 Loader 公共层（骨架预留）
// 职责：封装原版 MinecraftServer / ServerPlayer 通用桥接（聊天广播、命令执行、在线状态/TPS 采样），
// 供 :fabric 与 :neoforge 复用，避免重复实现。

dependencies {
    implementation("com.kurobridge:core")
}
