package net.hyprcore.gtksync

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import net.hyprcore.gtksync.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val passwords by lazy { PasswordStore(prefs) }
    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: FileAdapter
    private val files = ArrayList<RemoteFile>()
    private val folderStack = ArrayDeque<String>()
    private var serverName = ""
    private var busy = false
    private var pending: List<RemoteFile>? = null

    private val folderBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            goUp()
        }
    }

    private val storagePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val queued = pending
        pending = null
        if (queued == null) return@registerForActivityResult
        if (granted) {
            download(queued, publicStorage = true)
        } else {
            download(queued, publicStorage = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, folderBack)
        adapter = FileAdapter(
            onOpenFolder = { openFolder(it) },
            onUp = { goUp() },
            onDownload = { download(listOf(it)) },
        )
        binding.files.layoutManager = LinearLayoutManager(this)
        binding.files.adapter = adapter
        binding.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.setQuery(s?.toString().orEmpty())
                updateSearchEmpty()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.host.setText(prefs.getString(KEY_HOST, ""))
        binding.port.setText(prefs.getString(KEY_PORT, "8443"))
        binding.username.setText(prefs.getString(KEY_USER, "mimic"))
        binding.password.setText(passwords.load())

        binding.connect.setOnClickListener { connect() }
        binding.connectionHeader.setOnClickListener {
            setConnectionOpen(binding.connectionFields.visibility != View.VISIBLE)
        }
        binding.downloadAll.setOnClickListener { download(adapter.filesUnder(currentFolder())) }

        val open = savedInstanceState?.getBoolean(STATE_CONNECTION_OPEN)
            ?: binding.host.text.isNullOrBlank()
        setConnectionOpen(open)

        if (!binding.host.text.isNullOrBlank()) {
            connect()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_CONNECTION_OPEN, binding.connectionFields.visibility == View.VISIBLE)
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun connect() {
        val client = clientOrNull() ?: return
        setBusy(true)
        binding.status.setText(R.string.status_connecting)
        io.execute {
            try {
                val name = client.healthName()
                val listed = client.listFiles()
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    serverName = name
                    folderStack.clear()
                    files.clear()
                    files.addAll(listed)
                    adapter.submit(listed)
                    showFolderStatus()
                    setConnectionOpen(false)
                    setBusy(false)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    showError(error)
                    setBusy(false)
                }
            }
        }
    }

    private fun download(selected: List<RemoteFile>) {
        if (selected.isEmpty() || busy) return
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pending = selected
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        download(selected, publicStorage = true)
    }

    private fun download(selected: List<RemoteFile>, publicStorage: Boolean) {
        val client = clientOrNull() ?: return
        setBusy(true)
        io.execute {
            var saved = 0
            for ((index, file) in selected.withIndex()) {
                runOnUiThread {
                    binding.status.text = getString(
                        R.string.status_downloading,
                        index + 1,
                        selected.size,
                        file.path,
                    )
                }
                try {
                    writeFile(client, file, publicStorage)
                    saved++
                } catch (error: Exception) {
                    if (error.untrustedCertificate() != null) {
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            showError(error)
                            setBusy(false)
                        }
                        return@execute
                    }
                    runOnUiThread {
                        Toast.makeText(
                            this,
                            getString(R.string.download_failed, file.path),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
            val count = saved
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                binding.status.text = getString(R.string.status_done, count)
                setBusy(false)
            }
        }
    }

    private fun writeFile(client: SyncClient, file: RemoteFile, publicStorage: Boolean) {
        if (Build.VERSION.SDK_INT >= 29 && publicStorage) {
            val name = file.path.substringAfterLast('/')
            val parent = file.path.substringBeforeLast('/', "")
            val relative = if (parent.isEmpty()) "Download/GTKSync" else "Download/GTKSync/$parent"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.RELATIVE_PATH, relative)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("insert")
            try {
                contentResolver.openOutputStream(uri)?.use { client.download(file, it) }
                    ?: throw IOException("open")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } catch (error: Exception) {
                contentResolver.delete(uri, null, null)
                throw error
            }
            return
        }
        val root = if (publicStorage) {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "GTKSync")
        } else {
            File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "GTKSync")
        }
        val out = File(root, file.path)
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { client.download(file, it) }
    }

    private fun clientOrNull(): SyncClient? {
        val host = binding.host.text.toString().trim()
        if (host.isEmpty()) {
            toast(R.string.need_host)
            return null
        }
        val port = binding.port.text.toString().trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            toast(R.string.bad_port)
            return null
        }
        val user = binding.username.text.toString()
        val pass = binding.password.text.toString()
        prefs.edit()
            .putString(KEY_HOST, host)
            .putString(KEY_PORT, port.toString())
            .putString(KEY_USER, user)
            .apply()
        passwords.save(pass)
        return SyncClient(host, port, user, pass, prefs.getString(certKey(SyncClient.address(host, port)), null))
    }

    private fun openFolder(path: String) {
        folderStack.addLast(path)
        adapter.showDirectory(path)
        showFolderStatus()
    }

    private fun goUp() {
        if (folderStack.isEmpty()) return
        folderStack.removeLast()
        adapter.showDirectory(currentFolder())
        showFolderStatus()
    }

    private fun currentFolder(): String = folderStack.lastOrNull().orEmpty()

    private fun showFolderStatus() {
        folderBack.isEnabled = folderStack.isNotEmpty()
        updateSearchEmpty()
        val folder = currentFolder()
        binding.status.text = when {
            files.isEmpty() -> getString(R.string.status_empty)
            folder.isEmpty() -> getString(R.string.status_files, files.size, serverName)
            else -> getString(R.string.status_folder, folder)
        }
        binding.downloadAll.isEnabled = !busy && adapter.filesUnder(folder).isNotEmpty()
    }

    private fun updateSearchEmpty() {
        val searching = !binding.search.text.isNullOrBlank()
        binding.searchEmpty.visibility = if (searching && !adapter.hasMatches()) View.VISIBLE else View.GONE
    }

    private fun setBusy(value: Boolean) {
        busy = value
        binding.connect.isEnabled = !value
        binding.downloadAll.isEnabled = !value && adapter.filesUnder(currentFolder()).isNotEmpty()
    }

    private fun showError(error: Exception) {
        setConnectionOpen(true)
        val untrusted = error.untrustedCertificate()
        if (untrusted == null) {
            binding.status.text = errorMessage(error)
            return
        }
        binding.status.setText(R.string.not_trusted)
        askToTrust(untrusted.address, untrusted.fingerprint)
    }

    /** Shown the first time a server is used, and again if its certificate changes. */
    private fun askToTrust(address: String, fingerprint: String) {
        val key = certKey(address)
        val changed = prefs.contains(key)
        val grouped = fingerprint.chunked(4).chunked(4).joinToString("\n") { it.joinToString(" ") }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (changed) R.string.cert_changed_title else R.string.cert_new_title)
            .setMessage(
                getString(if (changed) R.string.cert_changed_message else R.string.cert_new_message, address, grouped),
            )
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(if (changed) R.string.cert_trust_new else R.string.cert_trust) { _, _ ->
                prefs.edit().putString(key, fingerprint).apply()
                connect()
            }
            .show()
    }

    private fun certKey(address: String): String = "cert:$address"

    private fun errorMessage(error: Exception): String {
        if (error is SyncException && error.code == 401) return getString(R.string.auth_failed)
        if (error is SyncException) return getString(R.string.http_error, error.code)
        return getString(R.string.connect_failed)
    }

    private fun setConnectionOpen(open: Boolean) {
        binding.connectionFields.visibility = if (open) View.VISIBLE else View.GONE
        binding.connectionChevron.rotation = if (open) 0f else -90f
        val host = binding.host.text.toString().trim()
        val user = binding.username.text.toString().trim()
        binding.connectionSummary.text = when {
            host.isEmpty() -> getString(R.string.connection_empty)
            user.isEmpty() -> host
            else -> getString(R.string.connection_summary, host, user)
        }
    }

    private fun toast(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val PREFS = "gtksync"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_USER = "user"
        private const val STATE_CONNECTION_OPEN = "connection_open"
    }
}
