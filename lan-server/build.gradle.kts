// Reusable "open my app from a computer on the same Wi-Fi" server.
//
// Pure Kotlin/JVM on purpose: it has no Android or MoneyLedger types, so any app (a task manager,
// a journal) can depend on it, hand it a PIN, a place to load its web files from and its own API
// routes, and get the PIN sign-in, sessions, static file serving and Wi-Fi address lookup for free.
plugins { alias(libs.plugins.kotlin.jvm) }

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }

dependencies {
  api(libs.ktor.server.core)
  implementation(libs.ktor.server.cio)
  implementation(libs.ktor.server.status.pages)
  api(libs.kotlinx.serialization.json)
  api(libs.kotlinx.coroutines.core)

  testImplementation(libs.ktor.server.test.host)
  testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
  testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
