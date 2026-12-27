plugins {
    id("com.android.library") version "9.5.3"
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("org.jetbrains.dokka") version "2.3.0"
}

group = "io.github.aaptho"
version = "0.1.0"

android {
    namespace = "io.github.aaptho.tableaux.epd"
    compileSdk = 37

    defaultConfig {
        minSdk = 30
    }

    buildFeatures {
        aidl = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    explicitApi()
    jvmToolchain(21)
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dokka {
    dokkaSourceSets.configureEach {
        perPackageOption {
            matchingRegex.set("com\\.example\\.epdservice(\\..*)?")
            suppress.set(true)
        }
    }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("androidx.annotation:annotation:1.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

mavenPublishing {
    coordinates(project.group.toString(), project.name, project.version.toString())
    publishToMavenCentral()
    signAllPublications()

    pom {
        name.set("Philips Tableaux EPD")
        description.set("Android client for the on-device Philips Tableaux EPD service.")
        url.set("https://github.com/aaptho/philips-tableaux-epd")
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/license/mit")
            }
        }
        developers {
            developer {
                id.set("aaptho")
                name.set("Aaron Thompson")
            }
        }
        scm {
            url.set("https://github.com/aaptho/philips-tableaux-epd")
            connection.set("scm:git:https://github.com/aaptho/philips-tableaux-epd.git")
            developerConnection.set("scm:git:ssh://git@github.com/aaptho/philips-tableaux-epd.git")
        }
    }
}
