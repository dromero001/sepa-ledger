package io.github.dromero001.sepaledger.app.ui

import java.nio.file.Path

/** The operating system's dialogs to pick files; the screens ask, the view models never do. */
interface FileDialogs {
    /** The folder the user chose, or null if they cancelled. */
    fun chooseFolder(title: String): Path?

    /** The file the user chose to save as (having agreed to replace it if it exists), or null if they cancelled. */
    fun chooseFileToSave(
        title: String,
        suggestedName: String,
    ): Path?

    /** The existing file the user chose to open, or null if they cancelled. */
    fun chooseFileToOpen(title: String): Path?
}
