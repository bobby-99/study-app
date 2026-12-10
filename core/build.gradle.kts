import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("org.jetbrains.kotlin.jvm") }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// core has no dependencies on purpose: it is plain Kotlin, so it is tested without a phone.
// Self-test (needs only kotlinc):
//   kotlinc core/src/main/kotlin/com/studyapp/core/*.kt core/src/test/kotlin/SelfTest.kt -include-runtime -d t.jar && java -jar t.jar

// Runs the self-test main in CI: gradle :core:selfTest
tasks.register<JavaExec>("selfTest") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("SelfTestKt")
}
