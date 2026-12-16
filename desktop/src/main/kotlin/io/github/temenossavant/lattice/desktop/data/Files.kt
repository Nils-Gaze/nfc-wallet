package io.github.temenossavant.lattice.desktop.data

import io.github.temenossavant.lattice.core.sync.SyncFolder
import io.github.temenossavant.lattice.core.sync.VaultSync
import io.github.temenossavant.lattice.core.vault.VaultRepository
import io.github.temenossavant.lattice.core.vault.VaultStorage
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** Where Lattice keeps its files on this computer. */
class AppPaths(val root: File) {
    val vaultDir = File(root, "vault")
    val settingsFile = File(root, "settings.json")

    init {
        vaultDir.mkdirs()
        privateDir(root); privateDir(vaultDir)
    }

    companion object {
        /** ~/.local/share/lattice-wallet on Linux (XDG), %APPDATA%\LatticeWallet on Windows. */
        fun default(): AppPaths {
            System.getenv("LATTICE_HOME")?.takeIf { it.isNotBlank() }?.let { return AppPaths(File(it)) }
            val os = System.getProperty("os.name").lowercase()
            val home = System.getProperty("user.home")
            val dir = when {
                os.contains("win") -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "LatticeWallet")
                os.contains("mac") -> File(home, "Library/Application Support/LatticeWallet")
                else -> File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "lattice-wallet")
            }
            return AppPaths(dir)
        }

        private fun privateDir(f: File) {
            runCatching { Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rwx------")) }
        }
    }
}

object AtomicFiles {
    /** Writes to a temp file, then renames it over the target, so a crash never leaves half a file. */
    fun write(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.outputStream().use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        runCatching { Files.setPosixFilePermissions(tmp.toPath(), PosixFilePermissions.fromString("rw-------")) }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

class DirVaultStorage(private val dir: File) : VaultStorage {
    init { dir.mkdirs() }
    override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.isFile }?.readBytes()
    override fun write(name: String, bytes: ByteArray) = AtomicFiles.write(File(dir, name), bytes)
    override fun delete(name: String) { File(dir, name).delete() }
    override fun list(): List<String> =
        dir.list()?.filter { !it.startsWith(".") && it != "password.json" }.orEmpty()
}

/** The shared sync folder (for example one Syncthing keeps in step with the phone). */
class DirSyncFolder(val dir: File) : SyncFolder {
    override fun list(): List<String> = dir.list()?.filter { VaultSync.isSyncFile(it) }.orEmpty()
    override fun read(name: String): ByteArray? = runCatching { File(dir, name).readBytes() }.getOrNull()
    override fun write(name: String, bytes: ByteArray) = AtomicFiles.write(File(dir, name), bytes)
    override fun modifiedAt(name: String): Long = File(dir, name).lastModified()

    /** Size and time of every other device's file; a change means there's something to pull. */
    fun remoteStamps(myId: String): Map<String, Long> =
        list().filter { VaultSync.deviceIdOf(it) != myId }.associateWith { File(dir, it).let { f -> f.lastModified() xor (f.length() shl 40) } }
}

enum class ThemeMode(val title: String) { SYSTEM("Match system"), LIGHT("Light"), DARK("Dark"), NEON("Neon (cyberpunk)") }

@Serializable
data class Prefs(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val autoLockMinutes: Int = 5,
    val clipboardClearSeconds: Int = 30,
    val syncFolder: String? = null,
)

/** Non-secret preferences, in the clear in settings.json. */
class DesktopSettings(private val file: File) {
    @Volatile var prefs: Prefs = runCatching {
        VaultRepository.json.decodeFromString(Prefs.serializer(), file.readText())
    }.getOrDefault(Prefs())
        private set

    val listeners = mutableListOf<(Prefs) -> Unit>()

    val syncFolder: String? get() = prefs.syncFolder

    @Synchronized fun update(change: (Prefs) -> Prefs) {
        prefs = change(prefs)
        runCatching { AtomicFiles.write(file, VaultRepository.json.encodeToString(Prefs.serializer(), prefs).toByteArray()) }
        listeners.forEach { it(prefs) }
    }
}
