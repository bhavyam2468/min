package dev.bhavyam.min.core

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps modules removable: the core never names a module, and no module reaches into another.
 * If this fails, the thing being shared belongs in the core, behind a contract.
 */
class ModuleBoundaryTest {

    private val root = File("src/main/java/dev/bhavyam/min")
    private val modules = File(root, "modules")

    private fun imports(f: File) = f.readLines().filter { it.startsWith("import dev.bhavyam.min.modules.") }

    @Test fun coreNeverImportsModules() {
        val offenders = root.walkTopDown()
            .filter { it.extension == "kt" && !it.path.startsWith(modules.path) }
            .flatMap { f -> imports(f).map { "${f.relativeTo(root)}: $it" } }
            .toList()
        assertTrue("core imports a module:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test fun modulesNeverImportEachOther() {
        val offenders = (modules.listFiles() ?: emptyArray()).filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
                imports(f).filterNot { it.startsWith("import dev.bhavyam.min.modules.${dir.name}.") }.map { "${f.relativeTo(root)}: $it" }
            }.toList()
        }
        assertTrue("a module imports another:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test fun everyModuleFolderDeclaresOneModule() {
        val declaration = Regex("""^object\s+\w+\s*:\s*Module\b""", RegexOption.MULTILINE)
        for (dir in (modules.listFiles() ?: emptyArray()).filter { it.isDirectory }) {
            val count = dir.walkTopDown().filter { it.extension == "kt" }.sumOf { declaration.findAll(it.readText()).count() }
            assertTrue("modules/${dir.name} declares $count modules (needs exactly 1)", count == 1)
        }
    }
}
