package io.github.dromero001.sepaledger.app.ui

import java.nio.file.Path

/** File dialogs that answer at once with the folder and the files a test chose. */
class FakeFileDialogs(
    var folder: Path? = Path.of("payments"),
    var file: Path? = Path.of("audit-log.csv"),
    var openFile: Path? = Path.of("statement.xml"),
) : FileDialogs {
    val asked = mutableListOf<String>()

    override fun chooseFolder(title: String): Path? = folder.also { asked += title }

    override fun chooseFileToSave(
        title: String,
        suggestedName: String,
    ): Path? = file.also { asked += title }

    override fun chooseFileToOpen(title: String): Path? = openFile.also { asked += title }
}
