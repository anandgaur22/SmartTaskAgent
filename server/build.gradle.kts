plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

group = "com.aimobilecoders.smarttaskagent"
version = "1.0.0"

kotlin {
    jvmToolchain(17)
}

application {
    // `./gradlew :server:run` boots this entry point.
    mainClass.set("com.aimobilecoders.smarttaskagent.server.ServerMainKt")
}

dependencies {
    // MCP server APIs (Server, addTool, mcpStreamableHttp, types).
    implementation(libs.mcp.kotlin.sdk)

    // Ktor server with the pure-Kotlin CIO engine.
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    // Console logging so `:server:run` prints what the server is doing.
    implementation(libs.logback.classic)
}
