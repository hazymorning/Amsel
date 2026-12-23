import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider

class AndroidPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val libs = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
        project.extensions.getByType(CommonExtension::class.java).apply {
            compileSdk = libs.number("compileSdk")
            defaultConfig.minSdk = libs.number("minSdk")
            compileOptions.sourceCompatibility = JavaVersion.VERSION_17
            compileOptions.targetCompatibility = JavaVersion.VERSION_17
            testOptions.unitTests.isIncludeAndroidResources = true
            lint.warningsAsErrors = true
        }
        val android = project.configurations.create("robolectricAndroid") {
            isCanBeConsumed = false
            isTransitive = false
        }
        project.dependencies.addProvider(android.name, libs.findLibrary("robolectric-android-all").get())
        project.tasks.withType(Test::class.java).configureEach {
            jvmArgumentProviders.add(OfflineAndroid(android))
        }
    }

    private fun VersionCatalog.number(version: String): Int = findVersion(version).get().requiredVersion.toInt()
}

class OfflineAndroid(@get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) val jars: FileCollection) :
    CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf(
        "-Drobolectric.offline=true",
        "-Drobolectric.dependency.dir=${jars.singleFile.parentFile}",
    )
}
