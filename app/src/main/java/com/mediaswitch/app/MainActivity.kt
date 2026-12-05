package com.mediaswitch.app

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private fun lp(w: Int, h: Int, wt: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, wt)

class MainActivity : Activity() {
    private lateinit var sp: SharedPreferences
    private lateinit var ui: Ui
    private lateinit var content: FrameLayout
    private val items = ArrayList<Item>()
    private val journal = ArrayList<JSession>()
    private var cur: JSession? = null
    private val statusViews = HashMap<String, TextView>()
    private val tabBtns = ArrayList<TextView>()
    private val errs = ArrayList<String>()
    private var listBox: LinearLayout? = null
    private var overall: ProgressBar? = null
    private var totalsView: TextView? = null
    private var tab = 0
    private var busy = false
    private var stop = false
    private var pendingFolder: ((String) -> Unit)? = null
    private val bg = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = getSharedPreferences("ms", MODE_PRIVATE)
        loadJournal()
        buildUi()
    }

    // ---------------- интерфейс ----------------

    private fun buildUi() {
        var idx = sp.getInt("theme", 0)
        if (idx < 0 || idx >= PALETTES.size) idx = 0
        val p = PALETTES[idx]
        var acc = p.accent
        val hex = sp.getString("accent", "") ?: ""
        if (hex.isNotEmpty()) {
            try {
                acc = Color.parseColor(hex)
            } catch (e: Exception) {
                acc = p.accent
            }
        }
        ui = Ui(this, p, acc, sp.getFloat("scale", 1.0f), sp.getInt("radius", 12))
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(p.bg)
        root.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8))
        root.addView(ui.text("MediaSwitch", 22f, p.text, true), lp(MATCH, WRAP))
        val tabRow = LinearLayout(this)
        tabRow.orientation = LinearLayout.HORIZONTAL
        tabBtns.clear()
        val names = listOf("Конвертер", "Журнал", "Настройки")
        for (i in names.indices) {
            val b = ui.btn(names[i], false) { showTab(i) }
            tabBtns.add(b)
            val l = lp(0, WRAP, 1f)
            l.rightMargin = ui.dp(6)
            tabRow.addView(b, l)
        }
        val tl = lp(MATCH, WRAP)
        tl.topMargin = ui.dp(6)
        tl.bottomMargin = ui.dp(6)
        root.addView(tabRow, tl)
        content = FrameLayout(this)
        root.addView(content, lp(MATCH, 0, 1f))
        setContentView(root)
        showTab(tab)
    }

    private fun showTab(i: Int) {
        tab = i
        for (k in tabBtns.indices) {
            val on = k == i
            tabBtns[k].background = ui.focusBg(if (on) ui.acc else ui.p.surface2)
            tabBtns[k].setTextColor(if (on) ui.onAcc else ui.p.text)
        }
        content.removeAllViews()
        listBox = null
        overall = null
        totalsView = null
        val v: View = when (i) {
            0 -> convertView()
            1 -> journalView()
            else -> settingsView()
        }
        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        if (i == 0) renderList()
    }

    private fun convertView(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val acts = listOf<Triple<String, Boolean, () -> Unit>>(
            Triple("+ Файлы", true, { pickFiles() }),
            Triple("Для всех файлов", false, { groupDialog() }),
            Triple("▶ Конвертировать", true, { startConvert() }),
            Triple("■ Стоп", false, { stopConvert() }),
            Triple("Очистить", false, { clearAll() })
        )
        for (a in acts) {
            val b = ui.btn(a.first, a.second, a.third)
            val l = lp(WRAP, WRAP)
            l.rightMargin = ui.dp(6)
            bar.addView(b, l)
        }
        val hsv = HorizontalScrollView(this)
        hsv.isHorizontalScrollBarEnabled = false
        hsv.addView(bar)
        col.addView(hsv, lp(MATCH, WRAP))
        val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        pb.max = 1000
        pb.progressTintList = ColorStateList.valueOf(ui.acc)
        overall = pb
        val pl = lp(MATCH, ui.dp(8))
        pl.topMargin = ui.dp(8)
        col.addView(pb, pl)
        val tv = ui.text("", 13f, ui.p.sub, false)
        totalsView = tv
        val tl = lp(MATCH, WRAP)
        tl.bottomMargin = ui.dp(6)
        col.addView(tv, tl)
        val sv = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        sv.addView(box)
        listBox = box
        col.addView(sv, lp(MATCH, 0, 1f))
        return col
    }

    private fun renderList() {
        val box = listBox ?: return
        box.removeAllViews()
        statusViews.clear()
        if (items.isEmpty()) {
            box.addView(ui.text("Список пуст. Нажмите «+ Файлы» и выберите видео (MKV, MP4, MOV, AVI…).", 15f, ui.p.sub, false))
        }
        for (m in items) {
            val l = lp(MATCH, WRAP)
            l.bottomMargin = ui.dp(8)
            box.addView(card(m), l)
        }
        updateTotals()
    }

    private fun updateTotals() {
        var a = 0L
        var b = 0L
        for (m in items) {
            a += m.info.size
            b += estimate(m)
        }
        totalsView?.text = "Файлов: ${items.size}   Исходники: ${hs(a)}   Итог ≈ ${hs(b)} (оценка)"
    }

    private fun audioShort(m: Item): String {
        if (m.audio < 0 || m.audio >= m.info.audio.size) return "нет звука"
        val t = m.info.audio[m.audio]
        val lang = if (t.lang.isEmpty()) "??" else t.lang
        return "${m.audio + 1}: $lang ${t.title}".trim()
    }

    private fun subShort(m: Item): String {
        if (m.sub == -1) return "нет"
        if (m.sub == -2) return "все"
        if (m.sub >= 0 && m.sub < m.info.subs.size) {
            val t = m.info.subs[m.sub]
            return "${m.sub + 1}: ${if (t.lang.isEmpty()) "??" else t.lang}"
        }
        return "нет"
    }

    private fun card(m: Item): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        row.isFocusable = true
        row.isClickable = true
        row.background = ui.focusBg(ui.p.surface)
        row.setOnClickListener { fileDialog(m) }
        val img = ImageView(this)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.setBackgroundColor(Color.BLACK)
        if (m.thumb.isNotEmpty()) img.setImageBitmap(BitmapFactory.decodeFile(m.thumb))
        row.addView(img, LinearLayout.LayoutParams(ui.dp(128), ui.dp(72)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ui.dp(10), 0, 0, 0)
        val name = ui.text(m.name, 15f, ui.p.text, true)
        name.maxLines = 2
        col.addView(name)
        col.addView(ui.text("${hms(m.info.duration)} · ${hs(m.info.size)} → ≈ ${hs(estimate(m))}", 13f, ui.acc, false))
        col.addView(ui.text("Звук: ${audioShort(m)} · Субтитры: ${subShort(m)}", 12f, ui.p.sub, false))
        col.addView(ui.text(FORMATS[m.fmt].title, 12f, ui.p.sub, false))
        val st = ui.text(m.status, 13f, ui.p.text, true)
        statusViews[m.id] = st
        col.addView(st)
        row.addView(col, lp(0, WRAP, 1f))
        return row
    }

    private fun setStatus(m: Item, s: String) {
        m.status = s
        statusViews[m.id]?.text = s
    }

    // ---------------- диалоги ----------------

    private fun firstFocusable(v: View): View? {
        if (v.isFocusable) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val r = firstFocusable(v.getChildAt(i))
                if (r != null) return r
            }
        }
        return null
    }

    private fun dialog(title: String, build: (LinearLayout, Dialog) -> Unit) {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.background = ui.shape(ui.p.surface)
        outer.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        val t = ui.text(title, 17f, ui.p.text, true)
        t.maxLines = 2
        val tl = lp(MATCH, WRAP)
        tl.bottomMargin = ui.dp(10)
        outer.addView(t, tl)
        val sv = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        sv.addView(box)
        outer.addView(sv, lp(MATCH, WRAP))
        build(box, d)
        d.setContentView(outer)
        val w = d.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            var width = (resources.displayMetrics.widthPixels * 0.9).toInt()
            if (width > ui.dp(560)) width = ui.dp(560)
            w.setLayout(width, WRAP)
        }
        d.setOnKeyListener { _, k, e ->
            if (k == KeyEvent.KEYCODE_BUTTON_A && e.action == KeyEvent.ACTION_UP) {
                d.currentFocus?.performClick()
                true
            } else {
                false
            }
        }
        d.setOnShowListener { firstFocusable(box)?.requestFocus() }
        d.show()
    }

    private fun addRow(box: LinearLayout, d: Dialog, text: String, primary: Boolean, act: () -> Unit) {
        val b = ui.btn(text, primary) {
            d.dismiss()
            act()
        }
        val l = lp(MATCH, WRAP)
        l.bottomMargin = ui.dp(6)
        box.addView(b, l)
    }

    private fun choose(title: String, list: List<String>, curIdx: Int, pick: (Int) -> Unit) {
        dialog(title) { box, d ->
            for (i in list.indices) {
                addRow(box, d, (if (i == curIdx) "● " else "○ ") + list[i], i == curIdx) { pick(i) }
            }
        }
    }

    private fun ask(title: String, init: String, ok: (String) -> Unit) {
        dialog(title) { box, d ->
            val e = EditText(this)
            e.setText(init)
            e.setTextColor(ui.p.text)
            e.setHintTextColor(ui.p.sub)
            e.setSingleLine(true)
            e.background = ui.shape(ui.p.surface2)
            e.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            box.addView(e, lp(MATCH, WRAP))
            val b = ui.btn("OK", true) {
                d.dismiss()
                ok(e.text.toString().trim())
            }
            val l = lp(MATCH, WRAP)
            l.topMargin = ui.dp(8)
            box.addView(b, l)
        }
    }

    private fun info(title: String, text: String) {
        dialog(title) { box, d ->
            val t = ui.text(text, 13f, ui.p.text, false)
            t.setTextIsSelectable(true)
            box.addView(t, lp(MATCH, WRAP))
            addRow(box, d, "Закрыть", true) {}
        }
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    private fun audioLabels(m: Item): List<String> {
        val r = ArrayList<String>()
        for (i in m.info.audio.indices) r.add(aLabel(i, m.info.audio[i]))
        if (r.isEmpty()) r.add("(в файле нет звука)")
        return r
    }

    private fun subLabels(m: Item): List<String> {
        val r = ArrayList<String>()
        r.add("Без субтитров")
        r.add("Все подходящие (если формат позволяет)")
        for (i in m.info.subs.indices) r.add(sLabel(i, m.info.subs[i]))
        return r
    }

    private fun fileDialog(m: Item) {
        dialog(m.name) { box, d ->
            addRow(box, d, "Звук: " + audioShort(m), true) {
                choose("Основная аудиодорожка", audioLabels(m), m.audio) { i ->
                    if (m.info.audio.isNotEmpty()) m.audio = i
                    renderList()
                }
            }
            addRow(box, d, "Субтитры: " + subShort(m), false) {
                val curIdx = if (m.sub == -1) 0 else if (m.sub == -2) 1 else m.sub + 2
                choose("Субтитры", subLabels(m), curIdx) { i ->
                    m.sub = if (i == 0) -1 else if (i == 1) -2 else i - 2
                    renderList()
                }
            }
            addRow(box, d, "Формат: " + FORMATS[m.fmt].title, false) {
                choose("Формат итога", FORMATS.map { it.title }, m.fmt) { i ->
                    m.fmt = i
                    renderList()
                }
            }
            addRow(box, d, "Папка: " + folderName(m.tree), false) {
                chooseFolder("Куда сохранить этот файл") { s ->
                    m.tree = s
                    renderList()
                }
            }
            addRow(box, d, "Кадр предпросмотра: ${m.pos}%", false) {
                val opts = listOf(0, 10, 25, 50, 75, 90)
                choose("Позиция кадра", opts.map { "$it%" }, opts.indexOf(m.pos)) { i ->
                    m.pos = opts[i]
                    bg.execute {
                        makeThumb(m)
                        runOnUiThread { renderList() }
                    }
                }
            }
            if (m.err.isNotEmpty()) {
                addRow(box, d, "Показать ошибку", false) { info("Ошибка конвертации", m.err) }
            }
            addRow(box, d, "Убрать из списка", false) {
                if (!busy) {
                    items.remove(m)
                    renderList()
                }
            }
        }
    }

    private fun folderName(tree: String): String {
        if (tree.isEmpty()) return "как в настройках"
        return try {
            Uri.parse(tree).lastPathSegment ?: "выбрана"
        } catch (e: Exception) {
            "выбрана"
        }
    }

    private fun chooseFolder(title: String, set: (String) -> Unit) {
        choose(title, listOf("Как в настройках", "Выбрать папку…"), -1) { i ->
            if (i == 0) set("") else pickFolder(set)
        }
    }

    private fun groupDialog() {
        if (items.isEmpty()) {
            toast("Сначала добавьте файлы")
            return
        }
        val kw = sp.getString("kw", "rus") ?: "rus"
        dialog("Для всех файлов (${items.size})") { box, d ->
            addRow(box, d, "Звук: автовыбор по слову «$kw»", true) { autoPick(true, kw) }
            addRow(box, d, "Субтитры: автовыбор по слову «$kw»", false) { autoPick(false, kw) }
            addRow(box, d, "Звук: дорожка №…", false) {
                choose("Номер дорожки для всех", listOf("№1", "№2", "№3", "№4", "№5", "№6"), -1) { i ->
                    for (m in items) {
                        if (i < m.info.audio.size) m.audio = i
                    }
                    renderList()
                }
            }
            addRow(box, d, "Субтитры: все / без…", false) {
                choose("Субтитры для всех", listOf("Без субтитров", "Все подходящие"), -1) { i ->
                    for (m in items) m.sub = if (i == 0) -1 else -2
                    renderList()
                }
            }
            addRow(box, d, "Формат для всех…", false) {
                choose("Формат для всех файлов", FORMATS.map { it.title }, -1) { i ->
                    for (m in items) m.fmt = i
                    renderList()
                }
            }
            addRow(box, d, "Папка для всех…", false) {
                chooseFolder("Куда сохранять все файлы") { s ->
                    for (m in items) m.tree = s
                    renderList()
                }
            }
            addRow(box, d, "Изменить слово автовыбора (язык или название)", false) {
                ask("Слово: rus, eng, Jaskier…", kw) { s ->
                    if (s.isNotEmpty()) sp.edit().putString("kw", s).apply()
                }
            }
        }
    }

    private fun autoPick(audio: Boolean, kw: String): Unit {
        val w = kw.lowercase(Locale.ROOT)
        var hit = 0
        for (m in items) {
            val list = if (audio) m.info.audio else m.info.subs
            for (i in list.indices) {
                val s = (list[i].lang + " " + list[i].title + " " + list[i].codec).lowercase(Locale.ROOT)
                if (s.contains(w)) {
                    if (audio) m.audio = i else m.sub = i
                    hit++
                    break
                }
            }
        }
        toast("Найдено в $hit из ${items.size} файлов")
        renderList()
    }

    // ---------------- файлы и папки ----------------

    @Suppress("DEPRECATION")
    private fun pickFiles() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "*/*"
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*", "application/x-matroska"))
            startActivityForResult(i, 1)
        } catch (e: Exception) {
            toast("На устройстве нет выбора файлов. Установите файловый менеджер.")
        }
    }

    @Suppress("DEPRECATION")
    private fun pickFolder(cb: (String) -> Unit) {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            pendingFolder = cb
            startActivityForResult(i, 2)
        } catch (e: Exception) {
            toast("На устройстве нет выбора папок.")
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == 1) {
            val uris = ArrayList<Uri>()
            val cd = data.clipData
            if (cd != null) {
                for (i in 0 until cd.itemCount) uris.add(cd.getItemAt(i).uri)
            } else {
                val u = data.data
                if (u != null) uris.add(u)
            }
            addUris(uris)
        } else if (requestCode == 2) {
            val u = data.data ?: return
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (e: Exception) {
            }
            val cb = pendingFolder
            pendingFolder = null
            if (cb != null) cb(u.toString())
        }
    }

    private fun nameOf(u: Uri): String {
        var n = ""
        try {
            val c = contentResolver.query(u, null, null, null, null)
            if (c != null) {
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) n = c.getString(i) ?: ""
                }
                c.close()
            }
        } catch (e: Exception) {
        }
        return if (n.isEmpty()) "video_" + System.currentTimeMillis() else n
    }

    private fun sizeOf(u: Uri): Long {
        var n = 0L
        try {
            val c = contentResolver.query(u, null, null, null, null)
            if (c != null) {
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.SIZE)
                    if (i >= 0 && !c.isNull(i)) n = c.getLong(i)
                }
                c.close()
            }
        } catch (e: Exception) {
        }
        return n
    }

    private fun addUris(uris: List<Uri>) {
        toast("Читаю файлы…")
        bg.execute {
            for (u in uris) {
                val name = nameOf(u)
                var inp: String? = null
                try {
                    inp = FFmpegKitConfig.getSafParameterForRead(this, u)
                } catch (e: Exception) {
                    inp = null
                }
                val info: Info? = if (inp != null) Probe.run(inp, sizeOf(u)) else null
                if (info == null) {
                    runOnUiThread { toast("Не удалось прочитать: $name") }
                    continue
                }
                val m = Item(UUID.randomUUID().toString().substring(0, 8), u, name, info)
                m.audio = defaultAudio(info)
                makeThumb(m)
                runOnUiThread {
                    var dup = false
                    for (x in items) {
                        if (x.uri == u) dup = true
                    }
                    if (!dup) items.add(m)
                    renderList()
                }
            }
        }
    }

    private fun makeThumb(m: Item) {
        if (m.info.video == null) return
        try {
            val f = File(cacheDir, "pv_" + m.id + ".png")
            val inp = FFmpegKitConfig.getSafParameterForRead(this, m.uri)
            val t = m.info.duration * m.pos / 100.0
            FFmpegKit.executeWithArguments(arrayOf("-y", "-ss", String.format(Locale.US, "%.2f", t), "-i", inp, "-frames:v", "1", "-vf", "scale=320:-2", f.absolutePath))
            if (f.exists()) m.thumb = f.absolutePath
        } catch (e: Exception) {
        }
    }

    private fun clearAll() {
        if (busy) {
            toast("Идёт конвертация")
            return
        }
        items.clear()
        renderList()
    }

    // ---------------- конвертация ----------------

    private fun startConvert() {
        if (busy) return
        if (items.isEmpty()) {
            toast("Список пуст")
            return
        }
        busy = true
        stop = false
        errs.clear()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val jobs = ArrayList<Item>(items)
        var total = 0.0
        for (m in jobs) total += if (m.info.duration > 0.0) m.info.duration else 1.0
        runJob(jobs, 0, 0.0, total)
    }

    private fun stopConvert() {
        if (!busy) return
        stop = true
        try {
            FFmpegKit.cancel()
        } catch (e: Exception) {
        }
    }

    private fun uniqueFile(dir: File, name: String, ext: String): File {
        var stem = name.substringBeforeLast('.', name)
        stem = stem.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        var f = File(dir, "$stem.$ext")
        var n = 1
        while (f.exists()) {
            f = File(dir, "$stem ($n).$ext")
            n++
        }
        return f
    }

    private fun runJob(jobs: List<Item>, i: Int, done: Double, total: Double) {
        if (stop || i >= jobs.size) {
            finishAll()
            return
        }
        val m = jobs[i]
        val f = FORMATS[m.fmt]
        val dur = if (m.info.duration > 0.0) m.info.duration else 1.0
        val next = done + dur
        var inp: String? = null
        try {
            inp = FFmpegKitConfig.getSafParameterForRead(this, m.uri)
        } catch (e: Exception) {
            inp = null
        }
        if (inp == null) {
            fail(m, "Не удалось открыть исходный файл")
            runJob(jobs, i + 1, next, total)
            return
        }
        val base = getExternalFilesDir(null) ?: filesDir
        val dir = File(base, "out")
        dir.mkdirs()
        val tmp = uniqueFile(dir, m.name, f.ext)
        setStatus(m, "0%")
        val args = buildArgs(inp, m, tmp.absolutePath)
        FFmpegKit.executeWithArgumentsAsync(args, { session ->
            val rc = session.returnCode
            val ok = ReturnCode.isSuccess(rc)
            val cancelled = ReturnCode.isCancel(rc)
            var log = ""
            if (!ok && !cancelled) {
                val all: String? = session.allLogsAsString
                log = if (all == null) "" else if (all.length > 1500) all.substring(all.length - 1500) else all
            }
            bg.execute { afterJob(jobs, i, next, total, m, f, tmp, ok, cancelled, log) }
        }, { _ -> }, { st ->
            val frac = (st.time.toDouble() / 1000.0 / dur).coerceIn(0.0, 1.0)
            runOnUiThread {
                setStatus(m, "" + (frac * 100.0).toInt() + "%")
                overall?.progress = (((done + frac * dur) / total) * 1000.0).toInt()
            }
        })
    }

    private fun afterJob(jobs: List<Item>, i: Int, next: Double, total: Double, m: Item, f: Fmt, tmp: File, ok: Boolean, cancelled: Boolean, log: String) {
        if (cancelled) {
            tmp.delete()
            runOnUiThread {
                setStatus(m, "отменено")
                finishAll()
            }
            return
        }
        if (!ok) {
            tmp.delete()
            runOnUiThread {
                fail(m, log)
                runJob(jobs, i + 1, next, total)
            }
            return
        }
        val newSize = tmp.length()
        var out = tmp.absolutePath
        var isUri = false
        var note = "готово"
        val own = sp.getString("outTree", "") ?: ""
        val tree = if (m.tree.isNotEmpty()) m.tree else own
        if (tree.isNotEmpty()) {
            val r = exportTo(tree, tmp, f.mime)
            if (r != null) {
                out = r
                isUri = true
            } else {
                note = "готово (файл в папке приложения)"
            }
        }
        val th = journalThumb(m)
        val e = JEntry(m.name, out, isUri, f.title.substringBefore(" ·"), m.info.size, newSize, audioShort(m), "готово", nowStr(), th)
        runOnUiThread {
            setStatus(m, "✔ $note")
            m.err = ""
            addJournal(e)
            overall?.progress = ((next / total) * 1000.0).toInt()
            runJob(jobs, i + 1, next, total)
        }
    }

    private fun fail(m: Item, log: String) {
        m.err = if (log.isEmpty()) "Неизвестная ошибка FFmpeg" else log
        setStatus(m, "✖ ошибка")
        errs.add(m.name)
        addJournal(JEntry(m.name, "", false, FORMATS[m.fmt].title.substringBefore(" ·"), m.info.size, 0L, audioShort(m), "ошибка", nowStr(), ""))
    }

    private fun finishAll() {
        busy = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (errs.isEmpty()) toast(if (stop) "Остановлено" else "Готово") else toast("Ошибок: ${errs.size}. Нажмите на файл → «Показать ошибку»")
    }

    private fun exportTo(tree: String, f: File, mime: String): String? {
        try {
            val t = Uri.parse(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
            val doc = DocumentsContract.createDocument(contentResolver, parent, mime, f.name) ?: return null
            val os = contentResolver.openOutputStream(doc) ?: return null
            os.use { o -> f.inputStream().use { i -> i.copyTo(o) } }
            f.delete()
            return doc.toString()
        } catch (e: Exception) {
            return null
        }
    }

    private fun journalThumb(m: Item): String {
        if (m.info.video == null) return ""
        try {
            val dir = File(filesDir, "thumbs")
            dir.mkdirs()
            val f = File(dir, "t_" + System.currentTimeMillis() + "_" + m.id + ".png")
            val inp = FFmpegKitConfig.getSafParameterForRead(this, m.uri)
            FFmpegKit.executeWithArguments(arrayOf("-y", "-ss", String.format(Locale.US, "%.1f", m.info.duration * 0.1), "-i", inp, "-frames:v", "1", "-vf", "scale=120:-2", f.absolutePath))
            return if (f.exists()) f.absolutePath else ""
        } catch (e: Exception) {
            return ""
        }
    }

    // ---------------- журнал ----------------

    private fun nowStr(): String = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())

    private fun addJournal(e: JEntry) {
        val existing = cur
        val c: JSession
        if (existing != null && journal.contains(existing)) {
            c = existing
        } else {
            c = JSession("Сессия " + SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date()), ArrayList())
            journal.add(c)
            cur = c
        }
        c.entries.add(e)
        saveJournal()
    }

    private fun saveJournal() {
        try {
            val arr = JSONArray()
            for (s in journal) {
                val o = JSONObject()
                o.put("title", s.title)
                val es = JSONArray()
                for (e in s.entries) {
                    val eo = JSONObject()
                    eo.put("name", e.name)
                    eo.put("out", e.out)
                    eo.put("isUri", e.isUri)
                    eo.put("fmt", e.fmt)
                    eo.put("oldB", e.oldB)
                    eo.put("newB", e.newB)
                    eo.put("aud", e.aud)
                    eo.put("res", e.res)
                    eo.put("time", e.time)
                    eo.put("thumb", e.thumb)
                    es.put(eo)
                }
                o.put("entries", es)
                arr.put(o)
            }
            File(filesDir, "journal.json").writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    private fun loadJournal() {
        try {
            val f = File(filesDir, "journal.json")
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val es = o.getJSONArray("entries")
                val list = ArrayList<JEntry>()
                for (k in 0 until es.length()) {
                    val eo = es.getJSONObject(k)
                    list.add(JEntry(eo.optString("name"), eo.optString("out"), eo.optBoolean("isUri"), eo.optString("fmt"), eo.optLong("oldB"), eo.optLong("newB"), eo.optString("aud"), eo.optString("res"), eo.optString("time"), eo.optString("thumb")))
                }
                journal.add(JSession(o.optString("title"), list))
            }
        } catch (e: Exception) {
        }
    }

    private fun journalView(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        sv.addView(col)
        if (journal.isEmpty()) col.addView(ui.text("Журнал пуст. Здесь появятся результаты конвертаций.", 15f, ui.p.sub, false))
        for (s in journal.reversed()) {
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = android.view.Gravity.CENTER_VERTICAL
            head.addView(ui.text(s.title + " (" + s.entries.size + ")", 16f, ui.acc, true), lp(0, WRAP, 1f))
            head.addView(ui.btn("Удалить сессию", false) {
                choose("Удалить сессию?", listOf("Только записи", "Записи и файлы", "Отмена"), -1) { i ->
                    if (i < 2) {
                        for (e in ArrayList<JEntry>(s.entries)) removeEntry(s, e, i == 1)
                        showTab(1)
                    }
                }
            })
            val hl = lp(MATCH, WRAP)
            hl.topMargin = ui.dp(10)
            hl.bottomMargin = ui.dp(6)
            col.addView(head, hl)
            for (e in s.entries.reversed()) {
                val l = lp(MATCH, WRAP)
                l.bottomMargin = ui.dp(6)
                col.addView(journalCard(s, e), l)
            }
        }
        return sv
    }

    private fun journalCard(s: JSession, e: JEntry): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = android.view.Gravity.CENTER_VERTICAL
        row.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8))
        row.isFocusable = true
        row.isClickable = true
        row.background = ui.focusBg(ui.p.surface)
        row.setOnClickListener { entryDialog(s, e) }
        val img = ImageView(this)
        img.scaleType = ImageView.ScaleType.CENTER_CROP
        img.setBackgroundColor(Color.BLACK)
        if (e.thumb.isNotEmpty() && File(e.thumb).exists()) img.setImageBitmap(BitmapFactory.decodeFile(e.thumb))
        row.addView(img, LinearLayout.LayoutParams(ui.dp(96), ui.dp(54)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ui.dp(10), 0, 0, 0)
        val n = ui.text(e.name, 14f, ui.p.text, true)
        n.maxLines = 2
        col.addView(n)
        val size = if (e.newB > 0L) "${hs(e.oldB)} → ${hs(e.newB)}" else hs(e.oldB)
        col.addView(ui.text("${e.fmt} · $size · ${e.time}", 12f, ui.p.sub, false))
        col.addView(ui.text("Звук: ${e.aud}", 12f, ui.p.sub, false))
        col.addView(ui.text(if (e.res == "готово") "✔ готово" else "✖ ошибка", 12f, if (e.res == "готово") ui.acc else ui.p.danger, true))
        row.addView(col, lp(0, WRAP, 1f))
        return row
    }

    private fun entryDialog(s: JSession, e: JEntry) {
        choose(e.name, listOf("Открыть файл", "Удалить запись", "Удалить запись и файл", "Закрыть"), -1) { i ->
            if (i == 0) openEntry(e)
            if (i == 1 || i == 2) {
                removeEntry(s, e, i == 2)
                showTab(1)
            }
        }
    }

    private fun removeEntry(s: JSession, e: JEntry, withFile: Boolean) {
        try {
            if (e.thumb.isNotEmpty()) File(e.thumb).delete()
            if (withFile && e.out.isNotEmpty()) {
                if (e.isUri) DocumentsContract.deleteDocument(contentResolver, Uri.parse(e.out)) else File(e.out).delete()
            }
        } catch (x: Exception) {
        }
        s.entries.remove(e)
        if (s.entries.isEmpty()) journal.remove(s)
        saveJournal()
    }

    private fun openEntry(e: JEntry) {
        if (e.out.isEmpty()) {
            toast("Файла нет (конвертация не удалась)")
            return
        }
        try {
            var mime = "video/*"
            for (f in FORMATS) {
                if (e.out.lowercase(Locale.ROOT).endsWith("." + f.ext)) mime = f.mime
            }
            val u: Uri = if (e.isUri) Uri.parse(e.out) else FileProvider.getUriForFile(this, "$packageName.files", File(e.out))
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(u, mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (x: Exception) {
            toast("Нет приложения для открытия. Путь: " + e.out)
        }
    }

    // ---------------- настройки ----------------

    private fun settingsView(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        sv.addView(col)
        val head = { t: String ->
            val l = lp(MATCH, WRAP)
            l.topMargin = ui.dp(14)
            l.bottomMargin = ui.dp(6)
            col.addView(ui.text(t, 16f, ui.acc, true), l)
        }
        val hrow = { views: List<View> ->
            val h = HorizontalScrollView(this)
            h.isHorizontalScrollBarEnabled = false
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            for (v in views) {
                val l = lp(WRAP, WRAP)
                l.rightMargin = ui.dp(6)
                r.addView(v, l)
            }
            h.addView(r)
            col.addView(h, lp(MATCH, WRAP))
        }
        head("Тема оформления")
        val curT = sp.getInt("theme", 0)
        hrow(PALETTES.indices.map { i ->
            ui.btn((if (i == curT) "● " else "") + PALETTES[i].name, i == curT) {
                sp.edit().putInt("theme", i).apply()
                buildUi()
            }
        })
        head("Акцентный цвет")
        val swatches = listOf("#FF9F1C", "#FF5A5F", "#E91E63", "#9C27B0", "#3F51B5", "#2196F3", "#00BCD4", "#009688", "#4CAF50", "#8BC34A", "#FFEB3B", "#FF7043")
        val sw = ArrayList<View>()
        for (hex in swatches) {
            val v = TextView(this)
            v.isFocusable = true
            v.isClickable = true
            v.background = ui.focusBg(Color.parseColor(hex))
            v.setOnClickListener {
                sp.edit().putString("accent", hex).apply()
                buildUi()
            }
            v.minimumWidth = ui.dp(48)
            v.minimumHeight = ui.dp(48)
            sw.add(v)
        }
        hrow(sw)
        hrow(listOf(
            ui.btn("Свой цвет (HEX)", false) {
                ask("HEX цвет, например #FF8800", sp.getString("accent", "") ?: "") { s ->
                    try {
                        Color.parseColor(s)
                        sp.edit().putString("accent", s).apply()
                        buildUi()
                    } catch (e: Exception) {
                        toast("Неверный цвет")
                    }
                }
            },
            ui.btn("Цвет из темы", false) {
                sp.edit().putString("accent", "").apply()
                buildUi()
            }
        ))
        head("Размер интерфейса")
        val scales = listOf(0.85f, 1.0f, 1.25f, 1.5f)
        val sNames = listOf("Мелкий", "Обычный", "Крупный", "Для ТВ")
        val curS = sp.getFloat("scale", 1.0f)
        hrow(scales.indices.map { i ->
            ui.btn((if (scales[i] == curS) "● " else "") + sNames[i], scales[i] == curS) {
                sp.edit().putFloat("scale", scales[i]).apply()
                buildUi()
            }
        })
        head("Скругление углов")
        val rads = listOf(0, 8, 12, 20, 32)
        val curR = sp.getInt("radius", 12)
        hrow(rads.map { r ->
            ui.btn((if (r == curR) "● " else "") + r, r == curR) {
                sp.edit().putInt("radius", r).apply()
                buildUi()
            }
        })
        head("Папка для готовых файлов")
        val out = sp.getString("outTree", "") ?: ""
        col.addView(ui.text(if (out.isEmpty()) "Сейчас: папка приложения (Android/data/com.mediaswitch.app/files/out)" else "Сейчас: " + folderName(out), 13f, ui.p.sub, false))
        hrow(listOf(
            ui.btn("Выбрать папку…", false) {
                pickFolder { s ->
                    sp.edit().putString("outTree", s).apply()
                    showTab(2)
                }
            },
            ui.btn("Папка приложения", false) {
                sp.edit().putString("outTree", "").apply()
                showTab(2)
            }
        ))
        head("О программе")
        var engine = "движок FFmpeg подключён"
        try {
            Class.forName("com.arthenica.ffmpegkit.FFmpegKit")
        } catch (t: Throwable) {
            engine = "ВНИМАНИЕ: движок FFmpeg не найден"
        }
        var ver = ""
        try {
            ver = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
        }
        col.addView(ui.text("MediaSwitch $ver · $engine", 13f, ui.p.text, false))
        col.addView(ui.text("Пульт: стрелки и OK. Геймпад: A — нажать, Y — добавить файлы, Start — конвертировать, L1/R1 — вкладки.", 13f, ui.p.sub, false))
        return sv
    }

    // ---------------- пульт и геймпад ----------------

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> {
                currentFocus?.performClick()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                showTab((tab + 2) % 3)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                showTab((tab + 1) % 3)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                startConvert()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                pickFiles()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
