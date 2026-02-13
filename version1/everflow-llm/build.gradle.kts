plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // 核心模块
    api(project(":everflow-core"))

    // 协程 — 异步编程基础
    api(libs.coroutines.core)

    // 序列化 — JSON 处理
    api(libs.serialization.json)

    // Ktor Client — HTTP 客户端
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)

    // ===== 测试依赖 =====
    testImplementation(libs.kotest.runner)
    testImplementation(libs.kotest.assertions)
    testImplementation(libs.kotest.property)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.logback.classic)
}
