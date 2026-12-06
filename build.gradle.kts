plugins {
    alias(libs.plugins.kotlin.jvm)
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
    sourceSets.test {
        kotlin.srcDir("src/testFixtures/kotlin")
    }
}

dependencies {
    implementation(libs.json)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}
