package net.hyprcore.gtksync

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import net.hyprcore.gtksync.databinding.ItemFileBinding
import net.hyprcore.gtksync.databinding.ItemFolderBinding

class FileAdapter(
    private val onOpenFolder: (String) -> Unit,
    private val onUp: () -> Unit,
    private val onDownload: (RemoteFile) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val files = ArrayList<RemoteFile>()
    private val rows = ArrayList<Row>()
    private var directory = ""
    private var query = ""

    fun submit(next: List<RemoteFile>) {
        files.clear()
        files.addAll(next)
        directory = ""
        rebuild()
    }

    fun showDirectory(path: String) {
        directory = path
        rebuild()
    }

    fun setQuery(text: String) {
        val next = text.trim()
        if (next == query) return
        query = next
        rebuild()
    }

    fun hasMatches(): Boolean = rows.any { it !is Row.Up }

    /** Files in this folder and every folder inside it. */
    fun filesUnder(directory: String): List<RemoteFile> {
        if (directory.isEmpty()) return files.toList()
        val prefix = "$directory/"
        return files.filter { it.path.startsWith(prefix) }
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Up -> VIEW_FOLDER
        is Row.Folder -> VIEW_FOLDER
        is Row.File -> VIEW_FILE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_FOLDER) {
            FolderHolder(ItemFolderBinding.inflate(inflater, parent, false))
        } else {
            FileHolder(ItemFileBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Up -> bindUp(holder as FolderHolder)
            is Row.Folder -> bindFolder(holder as FolderHolder, row)
            is Row.File -> bindFile(holder as FileHolder, row.file)
        }
    }

    override fun getItemCount(): Int = rows.size

    private fun bindUp(holder: FolderHolder) {
        val binding = holder.binding
        binding.folderIcon.setImageResource(R.drawable.ic_folder)
        binding.folderPath.text = binding.root.context.getString(R.string.folder_up)
        binding.folderCount.text = parentLabel()
        binding.chevron.rotation = 90f
        binding.root.setOnClickListener { onUp() }
    }

    private fun bindFolder(holder: FolderHolder, row: Row.Folder) {
        val binding = holder.binding
        binding.folderIcon.setImageResource(R.drawable.ic_folder)
        binding.folderPath.text = row.name
        binding.folderCount.text = binding.root.context.getString(R.string.folder_count, row.fileCount)
        binding.chevron.rotation = -90f
        binding.root.setOnClickListener { onOpenFolder(row.path) }
    }

    private fun bindFile(holder: FileHolder, file: RemoteFile) {
        val binding = holder.binding
        binding.fileIcon.setImageResource(FileIcons.forPath(file.path))
        binding.path.text = file.path.substringAfterLast('/')
        binding.meta.text = binding.root.context.getString(
            R.string.file_size_date,
            formatSize(file.size),
            formatWhen(file.ts),
        )
        binding.download.setOnClickListener { onDownload(file) }
    }

    private fun parentLabel(): String {
        val parent = directory.substringBeforeLast('/', "")
        return if (parent.isEmpty()) "/" else parent
    }

    private fun rebuild() {
        rows.clear()
        if (directory.isNotEmpty()) rows.add(Row.Up)
        val prefix = if (directory.isEmpty()) "" else "$directory/"
        val folders = LinkedHashMap<String, Int>()
        val here = ArrayList<RemoteFile>()
        for (file in files) {
            if (prefix.isNotEmpty() && !file.path.startsWith(prefix)) continue
            val rest = if (prefix.isEmpty()) file.path else file.path.removePrefix(prefix)
            val slash = rest.indexOf('/')
            if (slash < 0) {
                here.add(file)
            } else {
                val name = rest.substring(0, slash)
                val path = if (directory.isEmpty()) name else "$directory/$name"
                folders[path] = (folders[path] ?: 0) + 1
            }
        }
        val searching = query.isNotEmpty()
        val folderRows = folders.entries
            .map { Row.Folder(it.key, it.key.substringAfterLast('/'), it.value) }
            .filter { !searching || it.name.contains(query, ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
        val fileRows = here
            .filter { !searching || it.path.substringAfterLast('/').contains(query, ignoreCase = true) }
            .sortedBy { it.path.substringAfterLast('/').lowercase() }
            .map { Row.File(it) }
        rows.addAll(folderRows)
        rows.addAll(fileRows)
        notifyDataSetChanged()
    }

    private sealed class Row {
        data object Up : Row()
        data class Folder(val path: String, val name: String, val fileCount: Int) : Row()
        data class File(val file: RemoteFile) : Row()
    }

    private class FolderHolder(val binding: ItemFolderBinding) : RecyclerView.ViewHolder(binding.root)
    private class FileHolder(val binding: ItemFileBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        private const val VIEW_FOLDER = 0
        private const val VIEW_FILE = 1
    }
}
