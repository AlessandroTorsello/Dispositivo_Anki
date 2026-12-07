import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "it.dispositivoanki.bridge"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.dispositivoanki.bridge"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Firmata con la chiave di debug: l'APK si installa direttamente, non è per il Play Store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// MathJax 3 (tex-svg, un solo file con i font) incluso negli asset: le formule funzionano offline.
val mathJaxVersion = "3.2.2"
val mathJaxFile = layout.projectDirectory.file("src/main/assets/mathjax/tex-svg.js")
val downloadMathJax by tasks.registering {
    outputs.file(mathJaxFile)
    onlyIf { !mathJaxFile.asFile.exists() }
    doLast {
        val f = mathJaxFile.asFile
        f.parentFile.mkdirs()
        URI("https://cdn.jsdelivr.net/npm/mathjax@$mathJaxVersion/es5/tex-svg.js").toURL()
            .openStream().use { input -> f.outputStream().use { input.copyTo(it) } }
    }
}
tasks.named("preBuild") { dependsOn(downloadMathJax) }
