plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    // 核心模块
    api(project(":everflow-core"))

    // everflow-tools — 编译时可见，运行时不传递
    compileOnly(project(":everflow-tools"))

    // YAML frontmatter 解析
    implementation(libs.kaml)

    // ===== 测试依赖 =====
    testImplementation(libs.kotest.runner)
    testImplementation(libs.kotest.assertions)
    testImplementation(libs.kotest.property)
    testImplementation(libs.mockk)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.logback.classic)
}
