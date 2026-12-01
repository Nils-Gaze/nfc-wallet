package io.github.temenossavant.lattice.data

import android.util.AtomicFile
import io.github.temenossavant.lattice.core.vault.VaultStorage
import java.io.File

/** Vault files in the app's private storage, written atomically so a crash can't leave half a vault. */
class FileVaultStorage(private val dir: File) : VaultStorage {
    init { dir.mkdirs() }

    private fun file(name: String) = AtomicFile(File(dir, name))

    override fun read(name: String): ByteArray? {
        val f = file(name)
        return if (f.baseFile.exists()) f.readFully() else null
    }

    override fun write(name: String, bytes: ByteArray) {
        val f = file(name)
        val out = f.startWrite()
        try {
            out.write(bytes)
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
    }

    override fun delete(name: String) = file(name).delete()

    override fun list(): List<String> =
        dir.list()?.filter { !it.endsWith(".new") && !it.endsWith(".bak") }.orEmpty()
}
