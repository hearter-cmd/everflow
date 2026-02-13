plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // Kotlin 标准库
    implementation(libs.kotlin.stdlib)

    // 协程 — 异步编程基础
    api(libs.coroutines.core)

    // 序列化 — JSON/YAML 处理
    api(libs.serialization.json)
    api(libs.serialization.core)
    implementation(libs.kaml)
    implementation(libs.json.schema.validator)

    // 日志门面 — 不绑定具体实现
    api(libs.slf4j.api)

    // ===== 测试依赖 =====
    testImplementation(libs.kotest.runner)
    testImplementation(libs.kotest.assertions)
    testImplementation(libs.kotest.property)
    testImplementation(libs.kotest.datatest)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.logback.classic)
}
