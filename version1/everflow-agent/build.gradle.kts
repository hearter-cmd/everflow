plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // 核心模块
    api(project(":everflow-core"))

    // LLM 模块
    api(project(":everflow-llm"))

    // 工具模块
    api(project(":everflow-tools"))

    // 记忆模块
    implementation(project(":everflow-memory"))

    // 任务模块
    api(project(":everflow-task"))

    // Serialization (YAML + JSON)
    implementation(libs.kaml)
    implementation(libs.serialization.json)

    // ===== 测试依赖 =====
    testImplementation(libs.kotest.runner)
    testImplementation(libs.kotest.assertions)
    testImplementation(libs.kotest.property)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.logback.classic)
}
