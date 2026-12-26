plugins {
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api("com.google.guava:guava:33.7.2-android")
    // Pure-Java Snappy. Bedrock worlds use ZLIB_RAW, so Snappy is never used at
    // runtime, but keeping the iq80 implementation avoids the JNI xerial variant.
    implementation("org.iq80.snappy:snappy:0.4")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
