plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "de.dsadm.zeitkonto"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.dsadm.zeitkonto"
        minSdk = 26
        targetSdk = 37
        versionCode = 13
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release-Schlüssel liegt außerhalb des Repos; Pfad und Passwörter kommen aus
    // ~/.gradle/gradle.properties. Fehlen sie (fremder Klon, CI), bleibt release unsigniert.
    val releaseKeystore = providers.gradleProperty("ZEITKONTO_KEYSTORE_FILE").orNull
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.gradleProperty("ZEITKONTO_KEYSTORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("ZEITKONTO_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("ZEITKONTO_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Eigene App-ID: läuft neben der echten App (anderer Schlüssel, eigene Daten), sodass
        // Debug- und Gerätetests nie die Alltagsdaten anfassen.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Optimiert und signiert wie release, aber per installLokal direkt aufs eigene Gerät:
        // passt zu den über App Distribution verteilten Builds, Updates behalten die Daten.
        // Ohne Release-Schlüssel (fremder Klon) mit dem Debug-Schlüssel, damit der Build läuft.
        create("lokal") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        // Room-Schemas als Assets für Migrationstests. Robolectric liest die zusammengeführten
        // Assets der Debug-Variante; Release-Builds enthalten die Schemas nicht.
        getByName("debug").assets.directories.add("$projectDir/schemas")
    }

    // Englisch ist die Standardsprache (values/, siehe res/resources.properties), Deutsch liegt in
    // values-de/. Aus beidem entsteht die Sprachliste für die App-Sprache ab Android 13.
    androidResources {
        generateLocaleConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Die vorhandenen Tests prüfen deutsche Texte und Formate; Robolectric bekommt dafür
        // qualifiers=de-rDE (robolectric.properties), reine JVM-Tests diese Standard-Locale.
        unitTests.all {
            it.systemProperty("user.language", "de")
            it.systemProperty("user.country", "DE")
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

/*
 * Nach einer Installation per USB kompiliert Android nur die Baseline Profiles der Bibliotheken
 * vorab („speed-profile“), der eigene App-Code läuft zunächst im Interpreter/JIT – Seitenwechsel
 * ruckeln dann, bis das Gerät irgendwann nachts nachkompiliert. Deshalb danach vollständig AOT
 * kompilieren. Gerät wie bei install* über ANDROID_SERIAL wählbar.
 */
val aotKompilieren = tasks.register<Exec>("aotKompilieren") {
    group = "install"
    description = "Kompiliert die installierte App vollständig vorab (cmd package compile -m speed)."
    executable(androidComponents.sdkComponents.adb.get().asFile)
    args("shell", "cmd", "package", "compile", "-m", "speed", "-f", "de.dsadm.zeitkonto")
}
tasks.matching { it.name == "installLokal" }.configureEach { finalizedBy(aotKompilieren) }

dependencies {
    implementation(project(":domain"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    // Installiert die Baseline Profiles der Compose-Bibliotheken auch bei Installation per USB/APK
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.glance.appwidget.testing)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.truth)
}
