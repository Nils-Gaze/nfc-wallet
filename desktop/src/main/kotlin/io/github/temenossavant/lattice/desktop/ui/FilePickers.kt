package io.github.temenossavant.lattice.desktop.ui

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser

/** Native-looking file dialogs (GTK on Linux). Called on the UI thread; they block until closed. */
object FilePickers {
    var owner: Frame? = null

    fun openFile(title: String, extensions: List<String> = emptyList()): File? {
        val d = FileDialog(owner, title, FileDialog.LOAD)
        if (extensions.isNotEmpty()) d.setFilenameFilter { _, name -> extensions.any { name.lowercase().endsWith(".$it") } }
        d.isVisible = true
        return d.file?.let { File(d.directory, it) }
    }

    fun saveFile(title: String, suggested: String): File? {
        val d = FileDialog(owner, title, FileDialog.SAVE)
        d.file = suggested
        d.isVisible = true
        return d.file?.let { File(d.directory, it) }
    }

    fun chooseFolder(title: String, start: File? = null): File? {
        val c = JFileChooser(start ?: File(System.getProperty("user.home")))
        c.dialogTitle = title
        c.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        c.isAcceptAllFileFilterUsed = false
        return if (c.showDialog(owner, "Use this folder") == JFileChooser.APPROVE_OPTION) c.selectedFile else null
    }
}
