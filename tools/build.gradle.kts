plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("evalCorpus") {
    group = "verification"
    description = "Evaluates the parser against the anonymized SMS corpus and enforces accuracy targets."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.mizuq.tools.EvalCorpusMainKt")
    args(
        "--rules",
        rootProject.file("rules").absolutePath,
        "--corpus",
        rootProject.file("testdata/sms").absolutePath,
    )
}
