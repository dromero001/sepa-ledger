package io.github.dromero001.sepaledger.app.ui

import java.io.File
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter

/** The file dialogs of Swing, which every desktop platform has. */
class SwingFileDialogs : FileDialogs {
    private var lastFolder: File? = null

    override fun chooseFolder(title: String): Path? {
        val chooser =
            JFileChooser(lastFolder).apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
            }
        if (chooser.showDialog(null, "Choose") != JFileChooser.APPROVE_OPTION) return null
        return chooser.selectedFile.also { lastFolder = it }.toPath()
    }

    override fun chooseFileToSave(
        title: String,
        suggestedName: String,
    ): Path? {
        val chooser =
            JFileChooser(lastFolder).apply {
                dialogTitle = title
                selectedFile = File(lastFolder, suggestedName)
            }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
        val file = chooser.selectedFile
        lastFolder = file.parentFile
        val replace =
            !file.exists() ||
                JOptionPane.showConfirmDialog(
                    null,
                    "${file.name} already exists. Do you want to replace it?",
                    title,
                    JOptionPane.YES_NO_OPTION,
                ) == JOptionPane.YES_OPTION
        return if (replace) file.toPath() else null
    }

    override fun chooseFileToOpen(title: String): Path? {
        val chooser =
            JFileChooser(lastFolder).apply {
                dialogTitle = title
                fileFilter = FileNameExtensionFilter("ISO 20022 statements (*.xml)", "xml")
            }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
        return chooser.selectedFile.also { lastFolder = it.parentFile }.toPath()
    }
}
