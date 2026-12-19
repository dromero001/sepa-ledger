package io.github.dromero001.sepaledger.app.ui

import java.nio.file.Path

/** File dialogs that answer at once with the folder and the file a test chose. */
class FakeFileDialogs(
    var folder: Path? = Path.of("payments"),
    var file: Path? = Path.of("audit-log.csv"),
) : FileDialogs {
    val asked = mutableListOf<String>()

    override fun chooseFolder(title: String): Path? = folder.also { asked += title }

    override fun chooseFileToSave(
        title: String,
        suggestedName: String,
    ): Path? = file.also { asked += title }
}
