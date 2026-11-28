plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.sgh1101.watchinstall"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sgh1101.watchinstall"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 서명 키가 없으면 디버그 키로 서명해서 바로 설치 가능한 APK를 만든다.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/{AL2.0,LGPL2.1}",
            )
        }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val bundle = tasks.register<BundleWearHelperTask>("bundle${name}WearHelper") {
            dependsOn(":wear:assembleRelease")
            apkDir.set(project(":wear").layout.buildDirectory.dir("outputs/apk/release"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleWearHelperTask::outputDir)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)

    // ADB 프로토콜 (무선 디버깅 페어링 + TLS 연결)
    implementation(libs.libadb.android)
    // 페어링에 필요한 TLS 1.3 keying material export 지원
    implementation(libs.conscrypt.android)
    // ADB 키용 자체 서명 인증서 생성
    implementation(libs.bouncycastle.pkix)

    // 블루투스: 시계 자동 인식 + 시계 도우미 앱으로 APK 전송 (Wear OS Data Layer)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.wear.remote.interactions)
    implementation(libs.androidx.concurrent.futures)

    testImplementation(libs.junit)
}

/**
 * 시계 도우미 APK(:wear 의 release 빌드)를 폰 앱 assets/wear-helper.apk 로 넣는다.
 * 폰 앱이 Wi-Fi(ADB) 로 연결됐을 때 이 APK 를 시계에 한 번 설치해 두면, 그다음부터 블루투스로 설치할 수 있다.
 */
abstract class BundleWearHelperTask : DefaultTask() {
    @get:InputDirectory
    abstract val apkDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val apk = apkDir.get().asFile.listFiles { f -> f.extension == "apk" }?.singleOrNull()
            ?: throw GradleException("시계 도우미 APK 를 찾을 수 없어요: ${apkDir.get().asFile}")
        apk.copyTo(File(out, "wear-helper.apk"), overwrite = true)
    }
}
