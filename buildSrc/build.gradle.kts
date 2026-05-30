plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation("org.json:json:20240303")
    implementation("org.apache.commons:commons-math3:3.6.1")
}

dependencies {
    implementation("org.json:json:20240303")
    // Test dependencies for buildSrc unit tests
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.9.3")
}

tasks.test {
    useJUnitPlatform()
}
