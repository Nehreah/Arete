plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":feature:juegos"))
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
