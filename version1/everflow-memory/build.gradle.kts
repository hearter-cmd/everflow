plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // 核心模块
    api(project(":everflow-core"))

    // 序列化 — JSON 处理
    api(libs.serialization.json)

    // everflow-llm — 编译时可见，运行时不传递
    compileOnly(project(":everflow-llm"))

    // ===== 测试依赖 =====
    testImplementation(libs.kotest.runner)
    testImplementation(libs.kotest.assertions)
    testImplementation(libs.kotest.property)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.logback.classic)
}
