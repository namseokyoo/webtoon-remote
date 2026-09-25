package dev.personal.webtoonremote

import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks compiled Android call sites on the host; does not simulate an Activity/device launch. */
class LaunchInitializationTest {
    @Test
    fun coldLaunchCreatesDecorBeforeRequestingInsetsController() {
        val code = methodCode("configureSystemBars")
        val decor = code.indexOf("android/view/Window.getDecorView:")
        val controller = code.indexOf("android/view/Window.getInsetsController:")
        assertTrue("Expected API30+ insets-controller configuration in compiled method", controller >= 0)
        assertTrue("PhoneWindow may have null decor on cold launch: getDecorView must precede getInsetsController", decor >= 0 && decor < controller)
        val firstBranch = Regex("\\b(if[a-z_]*|goto|tableswitch|lookupswitch)\\b").find(code)?.range?.first ?: code.length
        assertTrue("Decor creation must be unconditional, before the API-level branch", decor < firstBranch)
    }

    @Test
    fun sliderTouchTargetDoesNotCallApi29OnlyProgressBarSetter() {
        val code = methodCode("addSlider")
        assertFalse("SeekBar.setMinHeight is API29+, but the app supports API26", code.contains("android/widget/SeekBar.setMinHeight:"))
        assertTrue("Use inherited View.setMinimumHeight for the 48dp touch target", code.contains("android/widget/SeekBar.setMinimumHeight:"))
        assertTrue("AbsSeekBar measures its own content; enforce the 48dp touch height with layout params", code.contains("android/widget/SeekBar.setLayoutParams:"))
    }

    private fun methodCode(name: String): String {
        val lines = disassembly.lines()
        val start = lines.indexOfFirst { it.startsWith("  private ") && it.contains(" $name(") }
        check(start >= 0) { "Compiled method not found: $name" }
        return lines.drop(start + 1)
            .takeWhile { !it.matches(Regex("^  (public|private|protected|static).*")) }
            .joinToString("\n")
    }

    companion object {
        private val disassembly: String by lazy {
            val directory = Files.createTempDirectory("webtoon-launch-bytecode-")
            val file = directory.resolve("MainActivity.class")
            try {
                val bytes = requireNotNull(LaunchInitializationTest::class.java.classLoader
                    .getResourceAsStream("dev/personal/webtoonremote/MainActivity.class"))
                    .use { it.readBytes() }
                Files.write(file, bytes)
                val executable = Path.of(System.getProperty("java.home"), "bin", "javap").toString()
                val process = ProcessBuilder(executable, "-c", "-p", file.toString())
                    .redirectErrorStream(true).start()
                val result = process.inputStream.bufferedReader().use { it.readText() }
                check(process.waitFor() == 0) { "javap failed: $result" }
                result
            } finally {
                Files.deleteIfExists(file)
                Files.deleteIfExists(directory)
            }
        }
    }
}
