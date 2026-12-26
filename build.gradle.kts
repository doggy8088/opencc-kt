import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // 升級會提高使用端的最低版本：編譯器最多讀得懂下一個 minor 版本的 metadata，所以 2.3 需要 Kotlin 2.2 以上。
    kotlin("jvm") version "2.3.20"
    `maven-publish`
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    // 專案沒有 Java 原始碼，這裡決定的是發布 metadata 宣告的最低 JVM 版本。
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    withSourcesJar()
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget = JvmTarget.JVM_1_8
        allWarningsAsErrors = true
        freeCompilerArgs.add("-Xjdk-release=1.8")
    }
}

tasks.test {
    useJUnitPlatform()
    // ReadmeTest 會讀這兩個值；宣告成輸入，README 或版本改了才會重跑。
    inputs.file("README.md")
    systemProperty("opencc.version", version)
}

tasks.withType<Jar>().configureEach {
    // 放在專屬資料夾：Android 打包時，不同套件的同名 META-INF 檔案會衝突。
    from("LICENSE-UNICODE.txt") { into("META-INF/opencc-kt") }
    from("LICENSE-OPENCC.txt") { into("META-INF/opencc-kt") }
}

publishing {
    publications.create<MavenPublication>("library") {
        from(components["java"])
        pom {
            name = "opencc-kt"
            description = "OpenCC for Kotlin：內建完整字典、locale preset、自訂轉換器與 XML-compatible HTML 轉換的純 Kotlin/JVM 實作，可用於 Android。"
            url = "https://github.com/doggy8088/opencc-kt"
            licenses {
                license {
                    name = "MIT License"
                    url = "https://github.com/doggy8088/opencc-kt/blob/main/LICENSE"
                }
            }
            developers {
                developer {
                    id = "doggy8088"
                    name = "Will 保哥"
                }
            }
            scm {
                url = "https://github.com/doggy8088/opencc-kt"
                connection = "scm:git:https://github.com/doggy8088/opencc-kt.git"
            }
        }
    }
    // ./gradlew publish -PmavenRepoDir=<資料夾>
    repositories.maven {
        url = uri(file(providers.gradleProperty("mavenRepoDir").getOrElse("build/maven-repo")))
    }
}
