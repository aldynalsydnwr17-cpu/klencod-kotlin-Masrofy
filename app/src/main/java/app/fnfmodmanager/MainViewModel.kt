package app.fnfmodmanager

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fnfmodmanager.data.CacheCleaner
import app.fnfmodmanager.data.Explore
import app.fnfmodmanager.data.ModExporter
import app.fnfmodmanager.data.ModStats
import app.fnfmodmanager.data.Net
import app.fnfmodmanager.data.GameBanana
import app.fnfmodmanager.data.Updater
import app.fnfmodmanager.data.ModEditor
import app.fnfmodmanager.data.ModToggle
import app.fnfmodmanager.data.SaveBackup
import app.fnfmodmanager.data.ActivityItem
import app.fnfmodmanager.data.ConflictMode
import app.fnfmodmanager.data.NotManagedException
import app.fnfmodmanager.data.InstallPhase
import app.fnfmodmanager.data.InstallUi
import app.fnfmodmanager.data.Installer
import app.fnfmodmanager.data.ModFormatException
import app.fnfmodmanager.data.ModInfo
import app.fnfmodmanager.data.ModSource
import app.fnfmodmanager.data.ModsRepository
import app.fnfmodmanager.data.PreparedMod
import app.fnfmodmanager.data.Prefs
import app.fnfmodmanager.data.PreviewPlayer
import app.fnfmodmanager.data.SafFs
import app.fnfmodmanager.data.SortMode
import app.fnfmodmanager.data.StatusFilter
import app.fnfmodmanager.data.ToastKind
import app.fnfmodmanager.data.ToastMsg
import app.fnfmodmanager.data.TreeModSource
import app.fnfmodmanager.data.UiState
import app.fnfmodmanager.data.ZipModSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context = app.applicationContext
    private val prefs = Prefs(ctx)
    private val repo = ModsRepository(ctx, prefs)
    private val installer = Installer(ctx)
    private val player = PreviewPlayer(ctx)

    val playerState: StateFlow<PreviewPlayer.State> = player.state

    private val _ui = MutableStateFlow(
        UiState(gameVersion = prefs.gameVersion, modsTree = restoreTree(), activity = prefs.activity, amoled = prefs.amoled),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var pending: ModSource? = null
    private var lastPrepared: PreparedMod? = null

    private var coverTarget: String? = null

    init {
        refreshGame()
        rescan()
        checkUpdate()
        _ui.update { it.copy(errors = prefs.errors) }
    }

    /** Looks at the phone: is the game installed, and which version does it report? */
    fun refreshGame() {
        refreshTools()
        val ver = runCatching {
            ctx.packageManager.getPackageInfo(Prefs.GAME_PACKAGE, 0).versionName ?: ""
        }.getOrNull()
        _ui.update { it.copy(gameInstalled = ver != null, gameInstalledVersion = ver?.takeIf { v -> v.isNotBlank() }) }
    }

    private fun treePath(uri: Uri?): String = uri?.let {
        runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull()?.let { id -> Uri.decode(id) }
    } ?: ""

    // ------------------------------------------------------------------ setup
    private fun restoreTree(): Uri? {
        val uri = prefs.modsTree?.let { Uri.parse(it) } ?: return null
        val granted = ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return if (granted) uri else null
    }

    fun setModsTree(uri: Uri) {
        viewModelScope.launch {
            // Some folders (e.g. Android/data picked directly on Android 11+) cannot be read or written by apps.
            val readable = withContext(Dispatchers.IO) { runCatching { SafFs(ctx.contentResolver, uri).children(SafFs(ctx.contentResolver, uri).rootDoc()); true }.getOrDefault(false) }
            if (!readable) {
                toast(ctx.getString(R.string.toast_folder_unsupported), ToastKind.ERROR)
                return@launch
            }
            saveModsTree(uri)
        }
    }

    private fun saveModsTree(uri: Uri) {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        prefs.modsTree = uri.toString()
        _ui.update { it.copy(modsTree = uri, gamePath = treePath(uri)) }
        toast(ctx.getString(R.string.toast_folder_saved))
        log(ctx.getString(R.string.log_folder_saved), true)
        rescan()
    }

    /** Forget the folder: releases the Android permission so the app can no longer touch it. */
    fun revokeTree() {
        val uri = _ui.value.modsTree ?: return
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        prefs.modsTree = null
        _ui.update { it.copy(modsTree = null, mods = emptyList(), gamePath = "", modsPathLabel = "") }
        toast(ctx.getString(R.string.toast_permission_revoked), ToastKind.INFO)
        log(ctx.getString(R.string.log_permission_revoked), true)
    }

    fun setAmoled(on: Boolean) {
        prefs.amoled = on
        _ui.update { it.copy(amoled = on) }
    }

    fun startCoverPick(mod: ModInfo) { coverTarget = mod.folderName }

    fun setCover(uri: Uri) {
        val folder = coverTarget ?: return
        coverTarget = null
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { repo.setCustomCover(folder, uri) }
            if (ok) {
                toast(ctx.getString(R.string.toast_cover_saved))
                log(ctx.getString(R.string.log_cover_fmt, folder), true)
                rescan()
            } else {
                toast(ctx.getString(R.string.toast_cover_invalid), ToastKind.ERROR)
            }
        }
    }

    fun resetCover(mod: ModInfo) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.clearCustomCover(mod.folderName) }
            toast(ctx.getString(R.string.toast_cover_reset), ToastKind.INFO)
            rescan()
        }
    }

    fun setGameVersion(version: String) {
        val v = version.trim()
        if (v.isEmpty()) return
        prefs.gameVersion = v
        _ui.update { it.copy(gameVersion = v, editVersion = false) }
        toast(ctx.getString(R.string.toast_version_saved))
        rescan()
    }

    // ------------------------------------------------------------------ permission guide, GameBanana, updates
    fun showPermGuide(show: Boolean) = _ui.update { it.copy(permGuide = show) }

    private var exploreGen = 0

    fun exploreSearch(q: String) {
        exploreGen++
        _ui.update { it.copy(explore = Explore(query = q)) }
        exploreLoad()
    }

    fun exploreLoad() {
        val e = _ui.value.explore
        if (e.loading || e.end) return
        val gen = exploreGen
        val page = e.page + 1
        _ui.update { it.copy(explore = it.explore.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { GameBanana.list(page, e.query) } }
            if (gen != exploreGen) return@launch
            _ui.update { s ->
                val ex = s.explore
                s.copy(explore = r.fold(
                    { p -> ex.copy(loading = false, items = ex.items + p.mods, page = page, end = p.mods.isEmpty(), popular = p.popular) },
                    { ex.copy(loading = false, error = it.message ?: it.javaClass.simpleName) },
                ))
            }
        }
    }

    private val dlCancel = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Stops the running download; the partial file is deleted by the download loop itself. */
    fun exploreCancel() = dlCancel.set(true)

    fun exploreInstall(mod: GameBanana.Mod) {
        val s = _ui.value
        if (s.explore.busyId != null) return
        if (s.modsTree == null) { toast(ctx.getString(R.string.toast_choose_folder), ToastKind.ERROR); return }
        dlCancel.set(false)
        _ui.update { it.copy(explore = it.explore.copy(busyId = mod.id, done = 0L, total = 0L)) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val files = GameBanana.files(mod.id)
                    if (files.isEmpty()) throw java.io.IOException(ctx.getString(R.string.gb_no_files))
                    val zip = files.firstOrNull { it.name.endsWith(".zip", true) }
                        ?: throw java.io.IOException(ctx.getString(R.string.gb_not_zip, files.first().name))
                    if (dlCancel.get()) throw Net.DownloadCancelled()
                    GameBanana.download(ctx, zip, { dlCancel.get() }) { d, t -> _ui.update { it.copy(explore = it.explore.copy(done = d, total = t)) } }
                }
            }
            _ui.update { it.copy(explore = it.explore.copy(busyId = null, done = 0L, total = 0L)) }
            r.onSuccess { openExternalZip(Uri.fromFile(it)) }
                .onFailure {
                    if (it is Net.DownloadCancelled) toast(ctx.getString(R.string.dl_cancelled), ToastKind.INFO)
                    else { logError(mod.name, it.message); toast(ctx.getString(R.string.gb_failed, it.message ?: ""), ToastKind.ERROR) }
                }
        }
    }

    private fun logError(where: String, msg: String?) {
        val list = (listOf(ActivityItem(System.currentTimeMillis(), "$where: ${msg ?: "?"}", false)) + prefs.errors).take(10)
        prefs.errors = list
        _ui.update { it.copy(errors = list) }
    }

    fun copyErrors() {
        val fmt = java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.US)
        val text = _ui.value.errors.joinToString("\n") { "[" + fmt.format(java.util.Date(it.time)) + "] " + it.text }
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("errors", text))
        toast(ctx.getString(R.string.errlog_copied))
    }

    fun exportMod(mod: ModInfo) {
        val tree = _ui.value.modsTree ?: return
        if (_ui.value.toggling != null) return
        _ui.update { it.copy(toggling = mod.folderName) } // same busy spinner as the enable switch
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ModExporter(ctx).export(tree, mod, _ui.value.gameVersion) } }
            _ui.update { it.copy(toggling = null) }
            r.onSuccess { ModExporter.share(ctx, it); log(ctx.getString(R.string.log_exported_fmt, mod.title), true) }
                .onFailure { logError(mod.title, it.message); toast(ctx.getString(R.string.export_failed, it.message ?: ""), ToastKind.ERROR) }
        }
    }

    private fun checkUpdate() {
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { Updater.check(ctx) }.getOrNull() }
            if (o != null) _ui.update { it.copy(update = o) }
        }
    }

    fun dismissUpdate() = _ui.update { it.copy(update = null, updateProgress = null) }

    fun applyUpdate() {
        val o = _ui.value.update ?: return
        if (_ui.value.updateProgress != null) return
        viewModelScope.launch {
            val ready = _ui.value.updateFile?.takeIf { it.exists() && it.name.contains("-${o.build}.") }
            _ui.update { it.copy(updateProgress = 0f) }
            val r = withContext(Dispatchers.IO) {
                runCatching { ready ?: Updater.download(ctx, o) { p -> _ui.update { it.copy(updateProgress = p) } } }
            }
            _ui.update { it.copy(updateProgress = null) }
            r.onSuccess { f ->
                _ui.update { it.copy(updateFile = f) }
                if (Updater.install(ctx, f)) _ui.update { it.copy(update = null) } else toast(ctx.getString(R.string.update_allow), ToastKind.INFO)
            }.onFailure { logError("update", it.message); toast(ctx.getString(R.string.update_failed, it.message ?: ""), ToastKind.ERROR) }
        }
    }

    // ------------------------------------------------------------------ edit mod, save backup, cache
    private val saves by lazy { SaveBackup(ctx) }
    private val editor by lazy { ModEditor(ctx) }
    private fun fmtTime(t: Long) = java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))

    fun refreshTools() {
        viewModelScope.launch(Dispatchers.IO) {
            val cache = runCatching { CacheCleaner.size(ctx) }.getOrDefault(0L)
            val last = runCatching { saves.list().firstOrNull() }.getOrNull()
            _ui.update { it.copy(cacheBytes = cache, lastBackupTime = last?.time ?: 0L, backupFiles = last?.files ?: 0) }
        }
    }

    fun startEdit(mod: ModInfo) = _ui.update { it.copy(editing = mod.folderName, editIcon = null) }
    fun cancelEdit() = _ui.update { it.copy(editing = null, editIcon = null) }

    fun pickEditIcon(uri: Uri) {
        viewModelScope.launch {
            val png = withContext(Dispatchers.IO) { editor.iconFromImage(uri) }
            if (png == null) toast(ctx.getString(R.string.edit_bad_image), ToastKind.ERROR) else _ui.update { it.copy(editIcon = png) }
        }
    }

    fun saveEdit(title: String, description: String) {
        val s = _ui.value
        val tree = s.modsTree ?: return
        val mod = s.mods.firstOrNull { it.folderName == s.editing } ?: return
        val icon = s.editIcon
        _ui.update { it.copy(editing = null, editIcon = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { editor.save(tree, mod, title, description, icon) } }
            r.onSuccess {
                if (icon != null) repo.clearCustomCover(mod.folderName) // the new icon is the cover now
                java.io.File(ctx.filesDir, "covers/${mod.folderName}.png").delete()
                toast(ctx.getString(R.string.edit_saved, title.ifBlank { mod.title })); log("عدّلت بيانات " + mod.title, true)
            }.onFailure { toast(ctx.getString(R.string.edit_failed, it.message ?: ""), ToastKind.ERROR) }
            rescan()
        }
    }

    private fun toolsRun(block: suspend (Uri) -> String) {
        val tree = _ui.value.modsTree ?: run { toast(ctx.getString(R.string.toast_choose_folder), ToastKind.ERROR); return }
        if (_ui.value.toolsBusy) return
        _ui.update { it.copy(toolsBusy = true) }
        viewModelScope.launch {
            val r = runCatching { block(tree) }
            _ui.update { it.copy(toolsBusy = false) }
            r.onSuccess { toast(it) }.onFailure {
                toast(if (it.message == "NO_SAVE") ctx.getString(R.string.backup_not_found) else ctx.getString(R.string.backup_failed, it.message ?: ""), ToastKind.ERROR)
            }
            refreshTools()
        }
    }

    fun backupSave() = toolsRun { tree -> withContext(Dispatchers.IO) { ctx.getString(R.string.backup_done_fmt, saves.backup(tree).files) } }

    fun askRestore() {
        if (saves.list().isEmpty()) toast(ctx.getString(R.string.backup_none), ToastKind.INFO) else _ui.update { it.copy(confirmRestore = true) }
    }

    fun cancelRestore() = _ui.update { it.copy(confirmRestore = false) }

    fun restoreSave() {
        _ui.update { it.copy(confirmRestore = false) }
        toolsRun { tree ->
            withContext(Dispatchers.IO) {
                val b = saves.list().firstOrNull() ?: throw java.io.IOException(ctx.getString(R.string.backup_none))
                ctx.getString(R.string.backup_restored_fmt, saves.restore(tree, b))
            }
        }
    }

    fun clearCache() {
        val st = _ui.value.install
        if (st is InstallUi.Running || st is InstallUi.Preparing) { toast(ctx.getString(R.string.cache_busy), ToastKind.INFO); return }
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { runCatching { CacheCleaner.clear(ctx) }.getOrDefault(0L) }
            toast(ctx.getString(R.string.cache_cleared_fmt, android.text.format.Formatter.formatShortFileSize(ctx, freed)))
            refreshTools()
        }
    }

    fun backupLabel(): String = _ui.value.let { if (it.lastBackupTime == 0L) ctx.getString(R.string.backup_none) else ctx.getString(R.string.backup_last_fmt, fmtTime(it.lastBackupTime), it.backupFiles) }

    fun setEnabled(mod: ModInfo, enable: Boolean) {
        val tree = _ui.value.modsTree ?: return
        if (_ui.value.toggling != null) return
        _ui.update { it.copy(toggling = mod.folderName) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ModToggle(ctx).setEnabled(tree, mod, enable) } }
            _ui.update { it.copy(toggling = null) }
            r.onSuccess {
                toast(ctx.getString(if (enable) R.string.toast_mod_enabled else R.string.toast_mod_disabled, mod.title))
                log(mod.title + if (enable) " اتفعّل" else " اتوقّف", true)
                rescan()
            }.onFailure {
                toast(it.message ?: ctx.getString(R.string.toast_toggle_failed, mod.title), ToastKind.ERROR)
                rescan()
            }
        }
    }

    fun rescan() {
        val tree = _ui.value.modsTree ?: return
        viewModelScope.launch {
            _ui.update { it.copy(loading = true) }
            val version = _ui.value.gameVersion
            val (mods, label) = withContext(Dispatchers.IO) {
                val list = runCatching { repo.scan(tree, version) }.getOrDefault(emptyList())
                val name = runCatching { SafFs(ctx.contentResolver, tree).rootName() }.getOrDefault("")
                list to (if (name == "mods" || name.isEmpty()) "mods" else "$name / mods")
            }
            _ui.update { it.copy(mods = mods, modsPathLabel = label, loading = false, gamePath = treePath(tree)) }
            val bytes = withContext(Dispatchers.IO) { runCatching { ModStats.totalBytes(ctx, tree, mods) }.getOrDefault(0L) }
            _ui.update { it.copy(statsBytes = bytes) }
        }
    }

    // ------------------------------------------------------------------ install flow
    private val zipQueue = ArrayDeque<Uri>()

    /** Up to two ZIPs picked together: installed one after the other (never both open at once, so memory stays flat). */
    fun pickZips(uris: List<Uri>) {
        if (uris.size > 2) toast(ctx.getString(R.string.dual_max), ToastKind.INFO)
        val pick = uris.take(2)
        zipQueue.clear()
        if (pick.size == 1) { pickZip(pick[0]); return }
        zipQueue.addAll(pick.drop(1))
        prepareSource(isZip = true, auto = true) { ZipModSource.open(ctx, pick[0]) }
    }

    private fun nextQueued() {
        val u = zipQueue.removeFirstOrNull() ?: return
        prepareSource(isZip = true, auto = true) { ZipModSource.open(ctx, u) }
    }

    fun pickZip(uri: Uri) = prepareSource(isZip = true) { ZipModSource.open(ctx, uri) }

    /** ZIP opened from outside the app (browser, file manager): prepared and installed straight away when nothing needs a decision. */
    fun openExternalZip(uri: Uri) = prepareSource(isZip = true, auto = true) { ZipModSource.open(ctx, uri) }

    fun pickSourceFolder(uri: Uri) = prepareSource(isZip = false) { TreeModSource.open(ctx, uri) }

    private fun prepareSource(isZip: Boolean, auto: Boolean = false, open: () -> ModSource) {
        viewModelScope.launch {
            closePending()
            _ui.update { it.copy(install = InstallUi.Preparing) }
            try {
                val src = withContext(Dispatchers.IO) { open() }
                pending = src
                val prepared = installer.prepare(src, isZip, _ui.value.modsTree)
                lastPrepared = prepared
                _ui.update { it.copy(install = InstallUi.Ready(prepared)) }
                val s = _ui.value
                if (auto && s.modsTree != null && !prepared.exists && s.gameVersion.isNotBlank()) confirmInstall(s.gameVersion)
            } catch (e: ModFormatException) {
                closePending()
                logError("ZIP", e.message)
                _ui.update { it.copy(install = InstallUi.Failed(e.message ?: "")) }
            } catch (e: Exception) {
                closePending()
                logError("ZIP", e.message)
                _ui.update {
                    it.copy(install = InstallUi.Failed(ctx.getString(R.string.install_read_failed), listOfNotNull(e.message)))
                }
            }
        }
    }

    fun confirmInstall(version: String, mode: ConflictMode = ConflictMode.NONE) {
        val p = (_ui.value.install as? InstallUi.Ready)?.prepared ?: return
        val tree = _ui.value.modsTree
        if (tree == null) {
            _ui.update { it.copy(install = InstallUi.Failed(ctx.getString(R.string.toast_choose_folder))) }
            return
        }
        val v = version.trim().ifEmpty { _ui.value.gameVersion }
        if (v != _ui.value.gameVersion) {
            prefs.gameVersion = v
            _ui.update { it.copy(gameVersion = v) }
        }
        viewModelScope.launch {
            fun running(phase: InstallPhase, done: Int, bytes: Long, current: String) =
                InstallUi.Running(p, phase, done, p.fileCount, bytes, p.totalBytes, current)

            _ui.update { it.copy(install = running(InstallPhase.PREPARE, 0, 0L, "")) }
            try {
                val result = installer.install(p, tree, v, mode) { phase, done, bytes, current ->
                    _ui.update { s -> if (s.install is InstallUi.Running) s.copy(install = running(phase, done, bytes, current)) else s }
                }
                prefs.installedByApp = prefs.installedByApp + result.folderName
                log(ctx.getString(R.string.log_installed_fmt, result.title), true)
                closePending()
                _ui.update { it.copy(install = InstallUi.Done(result)) }
                rescan()
                if (zipQueue.isNotEmpty()) { toast(ctx.getString(R.string.dual_next), ToastKind.INFO); kotlinx.coroutines.delay(1200); nextQueued() }
            } catch (e: Exception) {
                log(ctx.getString(R.string.log_install_failed_fmt, p.title), false)
                logError(p.title, e.message)
                _ui.update {
                    it.copy(install = InstallUi.Failed(ctx.getString(R.string.install_failed_body), listOfNotNull(e.message)))
                }
            }
        }
    }

    /** From the failure screen back to the summary of the same mod. */
    fun backToReady() {
        val p = lastPrepared
        _ui.update { it.copy(install = if (p != null && pending != null) InstallUi.Ready(p) else null) }
    }

    fun dismissInstall() {
        closePending()
        _ui.update { it.copy(install = null) }
        if (zipQueue.isNotEmpty()) nextQueued()
    }

    private fun closePending() {
        runCatching { pending?.close() }
        pending = null
    }

    // ------------------------------------------------------------------ mods
    fun askDelete(mod: ModInfo) {
        if (!mod.managed) {
            // Only files recorded in this app's own install manifest may be removed.
            toast(ctx.getString(R.string.toast_not_managed), ToastKind.INFO)
            return
        }
        _ui.update { it.copy(confirmDelete = mod.folderName) }
    }

    fun verify(mod: ModInfo) {
        val tree = _ui.value.modsTree ?: return
        _ui.update { it.copy(verifying = true, verify = null) }
        viewModelScope.launch {
            val report = runCatching { installer.verify(tree, mod, _ui.value.gameVersion) }.getOrNull()
            _ui.update { it.copy(verifying = false, verify = report) }
            if (report == null) toast(ctx.getString(R.string.toast_error_generic), ToastKind.ERROR)
        }
    }

    fun dismissVerify() = _ui.update { it.copy(verify = null, verifying = false) }

    fun cancelDelete() = _ui.update { it.copy(confirmDelete = null) }

    fun deleteConfirmed() {
        val name = _ui.value.confirmDelete ?: return
        val mod = _ui.value.mods.firstOrNull { it.folderName == name }
        val tree = _ui.value.modsTree
        _ui.update { it.copy(confirmDelete = null, detailName = null) }
        if (mod == null || tree == null) return
        viewModelScope.launch {
            val res = try { installer.uninstall(tree, mod) } catch (e: NotManagedException) { null } catch (e: Exception) { null }
            if (res != null) {
                if (res.removedFolder) repo.forget(mod)
                toast(
                    if (res.removedFolder) ctx.getString(R.string.toast_deleted) else ctx.getString(R.string.toast_deleted_partial, res.left),
                    if (res.removedFolder) ToastKind.SUCCESS else ToastKind.INFO,
                )
                log(ctx.getString(R.string.log_deleted_fmt, mod.title), true)
            } else {
                toast(ctx.getString(R.string.toast_error_generic), ToastKind.ERROR)
            }
            rescan()
        }
    }

    fun repatch(mod: ModInfo) {
        val tree = _ui.value.modsTree ?: return
        val version = _ui.value.gameVersion
        viewModelScope.launch {
            try {
                installer.repatch(tree, mod.docUri, version)
                toast(ctx.getString(R.string.toast_repatched))
                log(ctx.getString(R.string.log_repatched_fmt, mod.title, version), true)
            } catch (e: Exception) {
                toast(ctx.getString(R.string.toast_error_generic), ToastKind.ERROR)
            }
            rescan()
        }
    }

    fun toggleFavorite(mod: ModInfo) {
        val now = prefs.favorites
        prefs.favorites = if (mod.folderName in now) now - mod.folderName else now + mod.folderName
        _ui.update { s ->
            s.copy(mods = s.mods.map { if (it.folderName == mod.folderName) it.copy(favorite = !it.favorite) else it })
        }
    }

    // ------------------------------------------------------------------ preview player
    fun preview(mod: ModInfo) {
        val tree = _ui.value.modsTree ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { repo.findPreview(tree, mod) }.getOrNull() }
            if (found == null) {
                toast(ctx.getString(R.string.toast_preview_none), ToastKind.INFO)
                return@launch
            }
            if (!player.load(viewModelScope, found.second, "${mod.title} · ${found.first}")) {
                toast(ctx.getString(R.string.toast_preview_fail), ToastKind.ERROR)
            }
        }
    }

    fun togglePlay() = player.toggle(viewModelScope)

    fun seek(fraction: Float) = player.seek(fraction)

    fun toggleMute() = player.toggleMute()

    // ------------------------------------------------------------------ game
    fun launchGame() {
        val intent = ctx.packageManager.getLaunchIntentForPackage(Prefs.GAME_PACKAGE)
        if (intent == null) {
            toast(ctx.getString(R.string.toast_game_missing), ToastKind.ERROR)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }
    }

    // ------------------------------------------------------------------ ui state setters
    fun setQuery(q: String) = _ui.update { it.copy(query = q) }
    fun setFilter(f: StatusFilter) = _ui.update { it.copy(filter = f) }
    fun setSort(s: SortMode) = _ui.update { it.copy(sort = s) }
    fun openDetail(mod: ModInfo) = _ui.update { it.copy(detailName = mod.folderName) }
    fun closeDetail() = _ui.update { it.copy(detailName = null) }
    fun showActivity(show: Boolean) = _ui.update { it.copy(showActivity = show, unread = if (show) false else it.unread) }
    fun editVersion(show: Boolean) = _ui.update { it.copy(editVersion = show) }
    fun clearToast() = _ui.update { it.copy(toast = null) }

    fun toast(text: String, kind: ToastKind = ToastKind.SUCCESS) = _ui.update { it.copy(toast = ToastMsg(text, kind)) }

    private fun log(text: String, ok: Boolean) {
        val list = (listOf(ActivityItem(System.currentTimeMillis(), text, ok)) + prefs.activity).take(30)
        prefs.activity = list
        _ui.update { it.copy(activity = list, unread = true) }
    }

    override fun onCleared() {
        player.release()
        closePending()
    }
}
