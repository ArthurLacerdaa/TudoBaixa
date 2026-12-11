plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Assinatura do release: a chave fica FORA do projeto (~/.gradle/gradle.properties).
// Sem essas propriedades, o release sai com a chave de debug (instala igual, para testes).
val chave = providers.gradleProperty("SALVAI_STORE_FILE").orNull

android {
    namespace = "app.salvai"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.salvai"
        minSdk = 24
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }

    signingConfigs {
        if (chave != null) {
            create("release") {
                storeFile = file(chave)
                storePassword = providers.gradleProperty("SALVAI_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("SALVAI_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("SALVAI_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    splits {
        // O yt-dlp roda com um Python embutido. Um APK por tipo de processador de celular
        // (arm64 para quase todos os aparelhos atuais): bem menor que um APK com todos.
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            // Para testar no emulador do PC: ./gradlew assembleDebug -Pemulador
            if (providers.gradleProperty("emulador").isPresent) include("x86_64")
            isUniversalApk = false
        }
    }

    // A biblioteca do yt-dlp precisa das bibliotecas nativas extraídas no aparelho.
    packaging { jniLibs { useLegacyPackaging = true } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val ytdl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdl")

    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    // Lê o texto dos prints no próprio aparelho (modelo embutido, funciona sem internet)
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Capas dos vídeos na lista
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-ktx:1.13.1")
}
