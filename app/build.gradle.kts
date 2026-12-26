import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.navigation.safeargs)
    alias(libs.plugins.protobuf)
}

// Địa chỉ máy chủ: local.properties hoặc ~/.gradle/gradle.properties, không commit.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun setting(name: String, default: String): String =
    localProperties.getProperty(name) ?: providers.gradleProperty(name).orNull ?: default

android {
    namespace = "com.learninge.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.learninge.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            storeFile = rootProject.file(setting("learninge.releaseStoreFile", "learninge-release.jks"))
            storePassword = setting("learninge.releaseStorePassword", "")
            keyAlias = setting("learninge.releaseKeyAlias", "learninge")
            keyPassword = setting("learninge.releaseKeyPassword", "")
        }
    }

    buildTypes {
        debug {
            // debug.keystore là khoá debug cục bộ (bị .gitignore) — chỉ dùng khi có file, nếu không thì để Gradle
            // dùng khoá debug mặc định; nếu thiếu sẽ làm `assembleDebug` (và CI) thất bại.
            if (file("${rootDir}/debug.keystore").exists()) {
                signingConfig = signingConfigs.getByName("debugConfig")
            }
            enableUnitTestCoverage = true
            buildConfigField("String", "GRPC_HOST", "\"${setting("learninge.grpcHost", "10.0.2.2")}\"")
            buildConfigField("int", "GRPC_PORT", setting("learninge.grpcPort", "50051"))
            buildConfigField("boolean", "GRPC_TLS", setting("learninge.grpcTls", "false"))
            buildConfigField("String", "GRPC_LAN_HOSTS", "\"${setting("learninge.grpcLanHosts", "")}\"")
            // Web OAuth client ID của máy chủ (aud của ID token Google). Rỗng thì ẩn nút "Đăng nhập với Google".
            buildConfigField("String", "GOOGLE_WEB_CLIENT_ID",
                "\"${setting("learninge.googleWebClientId", "")}\"")
            // Cloudflare Turnstile ở màn Đăng ký: site key của widget và tên miền (vd learninge.example.com) đã khai
            // báo trong danh sách hostname của widget. Thiếu một trong hai thì không hiện widget.
            buildConfigField("String", "TURNSTILE_SITE_KEY", "\"${setting("learninge.turnstileSiteKey", "")}\"")
            buildConfigField("String", "TURNSTILE_HOST", "\"${setting("learninge.turnstileHost", "")}\"")
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            buildConfigField("String", "GRPC_HOST", "\"${setting("learninge.releaseGrpcHost", "")}\"")
            buildConfigField("int", "GRPC_PORT", setting("learninge.releaseGrpcPort", "443"))
            // Bản release luôn dùng TLS, không có cách tắt.
            buildConfigField("boolean", "GRPC_TLS", "true")
            buildConfigField("String", "GRPC_LAN_HOSTS", "\"\"")
            buildConfigField("String", "GOOGLE_WEB_CLIENT_ID",
                "\"${setting("learninge.googleWebClientId", "")}\"")
            buildConfigField("String", "TURNSTILE_SITE_KEY", "\"${setting("learninge.turnstileSiteKey", "")}\"")
            buildConfigField("String", "TURNSTILE_HOST", "\"${setting("learninge.turnstileHost", "")}\"")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.gridlayout)
    // Đăng nhập với Google qua Credential Manager.
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    implementation(libs.grpc.okhttp)
    implementation(libs.grpc.protobuf.lite)
    implementation(libs.grpc.stub)
    implementation(libs.protobuf.javalite)
    // Mã sinh của grpc-java dùng @javax.annotation.Generated, chỉ cần lúc biên dịch.
    compileOnly(libs.tomcat.annotations.api)

    testImplementation(libs.junit)
    // org.json của Android chỉ là bản giả khi chạy unit test trên JVM.
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
    plugins {
        create("grpc") {
            artifact = libs.grpc.protoc.gen.get().toString()
        }
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                create("java") {
                    option("lite")
                }
            }
            plugins {
                create("grpc") {
                    option("lite")
                }
            }
        }
    }
}

// proto là bản chép từ LearningE_Server: sửa tay thì build dừng.
val verifyProtoLock by tasks.registering {
    val protoDir = layout.projectDirectory.dir("src/main/proto").asFile
    inputs.dir(protoDir)
    doLast {
        val lockFile = File(protoDir, "proto.lock")
        if (!lockFile.exists()) {
            throw GradleException("Thiếu proto.lock; chạy tools/sync-proto.ps1 để đồng bộ từ LearningE_Server")
        }
        val locked = lockFile.readLines()
            .filter { it.startsWith("sha256 ") }
            .associate { line -> line.split(" ").let { it[1] to it[2] } }
        val actual = protoDir.walkTopDown().filter { it.extension == "proto" }.associate { file ->
            val text = file.readText().replace("\r\n", "\n")
            val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            file.relativeTo(protoDir).invariantSeparatorsPath to hash.joinToString("") { "%02x".format(it) }
        }
        if (locked != actual) {
            throw GradleException("proto khác proto.lock; chạy tools/sync-proto.ps1 thay vì sửa tay")
        }
    }
}

val checkReleaseServer by tasks.registering {
    val host = setting("learninge.releaseGrpcHost", "")
    doLast {
        if (host.isBlank()) {
            throw GradleException("Bản release cần learninge.releaseGrpcHost (TLS bắt buộc)")
        }
    }
}

// SeedFilesTest đọc thẳng các tệp này nên chúng phải là đầu vào, không thì Gradle bỏ qua test khi chỉ seed đổi.
tasks.withType<Test>().configureEach {
    inputs.files("src/main/assets/seed", "src/debug/assets/seed", "seed.lock")
}

tasks.configureEach {
    if (name.startsWith("generate") && name.endsWith("Proto")) dependsOn(verifyProtoLock)
    if (name == "preReleaseBuild") dependsOn(checkReleaseServer)
}
