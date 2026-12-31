// SPDX-License-Identifier: GPL-2.0-or-later
plugins {
	alias(libs.plugins.android)
	alias(libs.plugins.compose)
}

fun git(vararg args: String) = providers.exec { commandLine("git", *args) }.standardOutput.asText.get().trim()

android {
	namespace = "io.github.aliothlab.batterymonitor"
	compileSdk {
		version = release(37) { minorApiLevel = 2 }
	}
	buildToolsVersion = "37.0.0"

	defaultConfig {
		applicationId = "io.github.aliothlab.batterymonitor"
		minSdk = 37
		targetSdk = 37
		versionCode = git("rev-list", "--count", "HEAD").toInt()
		// the last release and the number of commits since then
		versionName = git("describe", "--always", "--dirty", "--match", "v*").removePrefix("v")
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
			vcsInfo.include = false
		}
	}

	// not used at runtime
	packaging {
		resources.excludes += listOf("META-INF/**", "kotlin/**", "DebugProbesKt.bin")
	}

	androidResources {
		localeFilters += listOf("en", "zh-rCN")
	}

	dependenciesInfo {
		includeInApk = false
	}

	lint {
		abortOnError = true
		warningsAsErrors = true
		checkDependencies = true
	}

	testOptions {
		unitTests {
			isIncludeAndroidResources = true
			all {
				// Robolectric loads native libraries.
				it.jvmArgs("--enable-native-access=ALL-UNNAMED")
				// render screenshots with hardware acceleration, like a device
				it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
				// Robolectric downloads its Android image itself, not through Gradle.
				it.systemProperty("robolectric.dependency.repo.url", providers.gradleProperty("mavenMirror").get())
			}
		}
	}
}

kotlin {
	compilerOptions {
		allWarningsAsErrors = true
	}
}

// Compose only needs it to iterate over paths, which the app does not do. The tests fail if this changes.
configurations.configureEach {
	exclude("androidx.graphics", "graphics-path")
}

dependencies {
	implementation(libs.activity)
	implementation(platform(libs.compose.bom))
	implementation(libs.material3)

	testImplementation(platform(libs.compose.bom))
	testImplementation(libs.compose.test)
	testImplementation(libs.robolectric)
	testImplementation(libs.junit)
}
