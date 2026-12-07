package com.mediaswitch.app

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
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
import android.widget.SeekBar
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

private val PAL: List<String> = listOf(
    "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4",
    "#009688", "#4CAF50", "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722",
    "#D32F2F", "#C2185B", "#7B1FA2", "#512DA8", "#303F9F", "#1976D2", "#0288D1", "#0097A7",
    "#00796B", "#388E3C", "#689F38", "#AFB42B", "#FBC02D", "#FFA000", "#F57C00", "#E64A19",
    "#FFFFFF", "#E0E0E0", "#9E9E9E", "#616161", "#37474F", "#212121", "#795548", "#000000"
)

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
    private var outView: TextView? = null
    private var tab = 0
    private var busy = false
    private var stop = false
    private var pendingFolder: ((String) -> Unit)? = null
    private val bg = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = getSharedPreferences("ms", MODE_PRIVATE)
        Lang.apply(sp.getString("lang", "") ?: "")
        Cfg.amode = sp.getInt("amode", 0)
        loadJournal()
        buildUi()
    }

    // ---------------- интерфейс ----------------

    private fun buildUi() {
        var idx = sp.getInt("theme", 0)
        if (idx < 0 || idx >= PALETTES.size) idx = 0
        var p = PALETTES[idx]
        val bgHex = sp.getString("bgc", "") ?: ""
        if (bgHex.isNotEmpty()) {
            try {
                p = derive(p, Color.parseColor(bgHex))
            } catch (e: Exception) {
            }
        }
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
        val names = listOf(tr("Конвертер"), tr("Журнал"), tr("Настройки"))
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

    private fun mix(a: Int, b: Int, r: Float): Int {
        val x = 1f - r
        return Color.rgb(
            (Color.red(a) * x + Color.red(b) * r).toInt(),
            (Color.green(a) * x + Color.green(b) * r).toInt(),
            (Color.blue(a) * x + Color.blue(b) * r).toInt()
        )
    }

    private fun derive(base: Palette, bg: Int): Palette {
        val lum = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        val fg = if (lum < 128.0) Color.WHITE else Color.BLACK
        return Palette(base.name, bg, mix(bg, fg, 0.08f), mix(bg, fg, 0.16f), mix(fg, bg, 0.04f), mix(bg, fg, 0.6f), base.accent, base.danger)
    }

    private fun hexOf(c: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and c)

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
        outView = null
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
            Triple(tr("+ Файлы"), true, { pickFiles() }),
            Triple(tr("Для всех файлов"), false, { groupDialog() }),
            Triple(tr("▶ Конвертировать"), true, { startConvert() }),
            Triple(tr("■ Стоп"), false, { stopConvert() }),
            Triple(tr("Очистить"), false, { clearAll() })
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
        val ov = ui.text(outPlaceText(), 12f, ui.p.sub, false)
        outView = ov
        col.addView(ov, lp(MATCH, WRAP))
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
            box.addView(ui.text(tr("Список пуст. Нажмите «+ Файлы» и выберите видео (MKV, MP4, MOV, AVI…)."), 15f, ui.p.sub, false))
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
        totalsView?.text = tf("Файлов: %d   Исходники: %s   Итог ≈ %s (оценка)", items.size, hs(a), hs(b))
    }

    private fun audioShort(m: Item): String {
        if (m.audio < 0 || m.audio >= m.info.audio.size) return tr("нет звука")
        val t = m.info.audio[m.audio]
        val lang = if (t.lang.isEmpty()) "??" else t.lang
        return "${m.audio + 1}: $lang ${t.title}".trim()
    }

    private fun subShort(m: Item): String {
        if (m.sub == -1) return tr("нет")
        if (m.sub == -2) return tr("все")
        if (m.sub >= 0 && m.sub < m.info.subs.size) {
            val t = m.info.subs[m.sub]
            return "${m.sub + 1}: ${if (t.lang.isEmpty()) "??" else t.lang}"
        }
        return tr("нет")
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
        col.addView(ui.text(tf("Звук: %s · Субтитры: %s", audioShort(m), subShort(m)), 12f, ui.p.sub, false))
        col.addView(ui.text(FORMATS[m.fmt].title, 12f, ui.p.sub, false))
        val st = ui.text(statusText(m), 13f, ui.p.text, true)
        statusViews[m.id] = st
        if (m.trimStart > 0.0 || m.trimEnd > 0.0) col.addView(ui.text("✂ " + trimText(m), 12f, ui.acc, false))
        col.addView(st)
        if (m.outPath.isNotEmpty()) col.addView(ui.text("→ " + m.outPath, 12f, ui.p.sub, false))
        row.addView(col, lp(0, WRAP, 1f))
        return row
    }

    private fun statusText(m: Item): String = when (m.stCode) {
        1 -> "" + m.pct + "%"
        2 -> tr("✔ готово")
        3 -> tr("✔ готово (файл в папке приложения)")
        4 -> tr("✖ ошибка")
        5 -> tr("отменено")
        else -> ""
    }

    private fun setStatus(m: Item, code: Int, pct: Int) {
        m.stCode = code
        m.pct = pct
        statusViews[m.id]?.text = statusText(m)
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
            addRow(box, d, tr("Закрыть"), true) {}
        }
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    private fun audioLabels(m: Item): List<String> {
        val r = ArrayList<String>()
        for (i in m.info.audio.indices) r.add(aLabel(i, m.info.audio[i]))
        if (r.isEmpty()) r.add(tr("(в файле нет звука)"))
        return r
    }

    private fun subLabels(m: Item): List<String> {
        val r = ArrayList<String>()
        r.add(tr("Без субтитров"))
        r.add(tr("Все подходящие (если формат позволяет)"))
        for (i in m.info.subs.indices) r.add(sLabel(i, m.info.subs[i]))
        return r
    }

    private fun fileDialog(m: Item) {
        dialog(m.name) { box, d ->
            addRow(box, d, tf("Звук: %s", audioShort(m)), true) {
                choose(tr("Основная аудиодорожка"), audioLabels(m), m.audio) { i ->
                    if (m.info.audio.isNotEmpty()) m.audio = i
                    renderList()
                }
            }
            addRow(box, d, tf("Субтитры: %s", subShort(m)), false) {
                val curIdx = if (m.sub == -1) 0 else if (m.sub == -2) 1 else m.sub + 2
                choose(tr("Субтитры"), subLabels(m), curIdx) { i ->
                    m.sub = if (i == 0) -1 else if (i == 1) -2 else i - 2
                    renderList()
                }
            }
            addRow(box, d, tf("Формат: %s", FORMATS[m.fmt].title), false) {
                choose(tr("Формат итога"), FORMATS.map { it.title }, m.fmt) { i ->
                    m.fmt = i
                    renderList()
                }
            }
            addRow(box, d, tf("Обрезка: %s", trimText(m)), false) { trimDialog(m) }
            addRow(box, d, tf("Папка: %s", folderName(m.tree)), false) {
                chooseFolder(tr("Куда сохранить этот файл")) { s ->
                    m.tree = s
                    renderList()
                }
            }
            addRow(box, d, tf("Кадр предпросмотра: %d%%", m.pos), false) {
                val opts = listOf(0, 10, 25, 50, 75, 90)
                choose(tr("Позиция кадра"), opts.map { "$it%" }, opts.indexOf(m.pos)) { i ->
                    m.pos = opts[i]
                    bg.execute {
                        makeThumb(m)
                        runOnUiThread { renderList() }
                    }
                }
            }
            if (m.outRef.isNotEmpty()) {
                addRow(box, d, tf("Путь: %s", m.outPath), false) { copyPath(m.outPath) }
                addRow(box, d, tr("Открыть файл"), false) { openRef(m.outRef, m.outIsUri, m.outPath) }
                addRow(box, d, tr("Открыть папку"), false) { openFolder(m.outRef, m.outIsUri, m.outPath) }
            }
            if (m.err.isNotEmpty()) {
                addRow(box, d, tr("Показать ошибку"), false) { info(tr("Ошибка конвертации"), m.err) }
            }
            addRow(box, d, tr("Убрать из списка"), false) {
                if (!busy) {
                    items.remove(m)
                    renderList()
                }
            }
        }
    }

    private fun trimText(m: Item): String {
        if (m.trimStart <= 0.0 && m.trimEnd <= 0.0) return tr("весь файл")
        return hms(m.trimStart) + " – " + (if (m.trimEnd > 0.0) hms(m.trimEnd) else tr("конец"))
    }

    private fun trimDialog(m: Item) {
        val startInit = if (m.trimStart > 0.0) hms(m.trimStart) else "0"
        ask(tr("Начало (сек или ч:мм:сс)"), startInit) { s ->
            val st = parseTime(s)
            if (st == null || st < 0.0 || st >= m.info.duration) {
                toast(tr("Неверное время"))
            } else {
                val endInit = if (m.trimEnd > 0.0) hms(m.trimEnd) else ""
                ask(tr("Конец (пусто = до конца)"), endInit) { e ->
                    if (e.isEmpty()) {
                        m.trimStart = st
                        m.trimEnd = 0.0
                        renderList()
                    } else {
                        val en = parseTime(e)
                        if (en == null || en <= st) {
                            toast(tr("Неверное время"))
                        } else {
                            m.trimStart = st
                            m.trimEnd = if (en >= m.info.duration) 0.0 else en
                            renderList()
                        }
                    }
                }
            }
        }
    }

    private fun prettyId(id: String): String = if (id.startsWith("primary:")) id.substring(8) else id

    private fun folderName(tree: String): String {
        if (tree.isEmpty()) return tr("как в настройках")
        return try {
            prettyId(Uri.parse(tree).lastPathSegment ?: tr("выбрана"))
        } catch (e: Exception) {
            tr("выбрана")
        }
    }

    private fun chooseFolder(title: String, set: (String) -> Unit) {
        choose(title, listOf(tr("Как в настройках"), tr("Выбрать папку…")), -1) { i ->
            if (i == 0) set("") else pickFolder(set)
        }
    }

    private fun groupDialog() {
        if (items.isEmpty()) {
            toast(tr("Сначала добавьте файлы"))
            return
        }
        val kw = sp.getString("kw", "rus") ?: "rus"
        dialog(tf("Для всех файлов (%d)", items.size)) { box, d ->
            addRow(box, d, tf("Звук: автовыбор по слову «%s»", kw), true) { autoPick(true, kw) }
            addRow(box, d, tf("Субтитры: автовыбор по слову «%s»", kw), false) { autoPick(false, kw) }
            addRow(box, d, tr("Звук: дорожка №…"), false) {
                choose(tr("Номер дорожки для всех"), listOf("№1", "№2", "№3", "№4", "№5", "№6"), -1) { i ->
                    for (m in items) {
                        if (i < m.info.audio.size) m.audio = i
                    }
                    renderList()
                }
            }
            addRow(box, d, tr("Субтитры: все / без…"), false) {
                choose(tr("Субтитры для всех"), listOf(tr("Без субтитров"), tr("Все подходящие")), -1) { i ->
                    for (m in items) m.sub = if (i == 0) -1 else -2
                    renderList()
                }
            }
            addRow(box, d, tr("Формат для всех…"), false) {
                choose(tr("Формат для всех файлов"), FORMATS.map { it.title }, -1) { i ->
                    for (m in items) m.fmt = i
                    renderList()
                }
            }
            addRow(box, d, tr("Папка для всех…"), false) {
                chooseFolder(tr("Куда сохранять все файлы")) { s ->
                    for (m in items) m.tree = s
                    renderList()
                }
            }
            addRow(box, d, tr("Изменить слово автовыбора (язык или название)"), false) {
                ask("rus, eng, Jaskier…", kw) { s ->
                    if (s.isNotEmpty()) sp.edit().putString("kw", s).apply()
                }
            }
        }
    }

    private fun autoPick(audio: Boolean, kw: String) {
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
        toast(tf("Найдено в %d из %d файлов", hit, items.size))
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
            toast(tr("На устройстве нет выбора файлов. Установите файловый менеджер."))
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
            toast(tr("На устройстве нет выбора папок."))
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
        toast(tr("Читаю файлы…"))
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
                    runOnUiThread { toast(tf("Не удалось прочитать: %s", name)) }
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
            toast(tr("Идёт конвертация"))
            return
        }
        items.clear()
        renderList()
    }

    // ---------------- конвертация ----------------

    private fun startConvert() {
        if (busy) return
        if (items.isEmpty()) {
            toast(tr("Список пуст"))
            return
        }
        busy = true
        stop = false
        errs.clear()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val jobs = ArrayList<Item>(items)
        var total = 0.0
        for (m in jobs) total += if (effDur(m) > 0.0) effDur(m) else 1.0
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
        val dur = if (effDur(m) > 0.0) effDur(m) else 1.0
        val next = done + dur
        var inp: String? = null
        try {
            inp = FFmpegKitConfig.getSafParameterForRead(this, m.uri)
        } catch (e: Exception) {
            inp = null
        }
        if (inp == null) {
            fail(m, tr("Не удалось открыть исходный файл"))
            runJob(jobs, i + 1, next, total)
            return
        }
        val base = getExternalFilesDir(null) ?: filesDir
        val dir = File(base, "out")
        dir.mkdirs()
        val tmp = uniqueFile(dir, m.name, f.ext)
        setStatus(m, 1, 0)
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
                setStatus(m, 1, (frac * 100.0).toInt())
                overall?.progress = (((done + frac * dur) / total) * 1000.0).toInt()
            }
        })
    }

    private fun afterJob(jobs: List<Item>, i: Int, next: Double, total: Double, m: Item, f: Fmt, tmp: File, ok: Boolean, cancelled: Boolean, log: String) {
        if (cancelled) {
            tmp.delete()
            runOnUiThread {
                setStatus(m, 5, 0)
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
        val own = sp.getString("outTree", "") ?: ""
        val tree = if (m.tree.isNotEmpty()) m.tree else own
        var ref = tmp.absolutePath
        var isUri = false
        var path = tmp.absolutePath
        var code = 3
        val ex = exportFile(tree, tmp, f.mime, !f.hasVideo)
        if (ex != null) {
            ref = ex.ref
            isUri = ex.isUri
            path = ex.path
            code = 2
        }
        val th = journalThumb(m)
        val e = JEntry(m.name, ref, isUri, f.short, m.info.size, newSize, audioShort(m), "ok", nowStr(), th, path)
        runOnUiThread {
            m.outRef = ref
            m.outIsUri = isUri
            m.outPath = path
            m.err = ""
            setStatus(m, code, 0)
            addJournal(e)
            overall?.progress = ((next / total) * 1000.0).toInt()
            runJob(jobs, i + 1, next, total)
        }
    }

    private fun fail(m: Item, log: String) {
        m.err = if (log.isEmpty()) tr("Неизвестная ошибка FFmpeg") else log
        setStatus(m, 4, 0)
        errs.add(m.name)
        addJournal(JEntry(m.name, "", false, FORMATS[m.fmt].short, m.info.size, 0L, audioShort(m), "err", nowStr(), "", ""))
    }

    private fun finishAll() {
        busy = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (errs.isEmpty()) {
            toast(if (stop) tr("Остановлено") else tr("Готово"))
        } else {
            toast(tf("Ошибок: %d. Нажмите на файл → «Показать ошибку»", errs.size))
        }
        renderList()
    }

    private class Exported(val ref: String, val isUri: Boolean, val path: String)

    private fun copyStream(f: File, u: Uri): Boolean {
        val os = contentResolver.openOutputStream(u) ?: return false
        os.use { o -> f.inputStream().use { i -> i.copyTo(o) } }
        return true
    }

    private fun exportFile(tree: String, f: File, mime: String, isAudio: Boolean): Exported? {
        try {
            if (tree.isNotEmpty()) {
                val t = Uri.parse(tree)
                val parent = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
                val doc = DocumentsContract.createDocument(contentResolver, parent, mime, f.name) ?: return null
                if (!copyStream(f, doc)) return null
                f.delete()
                return Exported(doc.toString(), true, prettyId(DocumentsContract.getDocumentId(doc)))
            }
            if (Build.VERSION.SDK_INT >= 29) {
                val dirName = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
                val values = ContentValues()
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, dirName + "/MediaSwitch")
                val coll: Uri = if (isAudio) {
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val u = contentResolver.insert(coll, values) ?: return null
                if (!copyStream(f, u)) return null
                f.delete()
                var shown = f.name
                val c = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                if (c != null) {
                    if (c.moveToFirst()) shown = c.getString(0) ?: shown
                    c.close()
                }
                return Exported(u.toString(), true, dirName + "/MediaSwitch/" + shown)
            }
        } catch (e: Exception) {
        }
        return null
    }

    private fun appOutDir(): File {
        val base = getExternalFilesDir(null) ?: filesDir
        val d = File(base, "out")
        d.mkdirs()
        return d
    }

    private fun outPlaceText(): String {
        val tree = sp.getString("outTree", "") ?: ""
        val place = if (tree.isNotEmpty()) {
            folderName(tree)
        } else if (Build.VERSION.SDK_INT >= 29) {
            "Movies/MediaSwitch, Music/MediaSwitch"
        } else {
            appOutDir().absolutePath
        }
        return tf("Сохранять в: %s", place)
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
            c = JSession(tf("Сессия %s", SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date())), ArrayList())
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
                    eo.put("path", e.path)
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
                    list.add(JEntry(eo.optString("name"), eo.optString("out"), eo.optBoolean("isUri"), eo.optString("fmt"), eo.optLong("oldB"), eo.optLong("newB"), eo.optString("aud"), eo.optString("res"), eo.optString("time"), eo.optString("thumb"), eo.optString("path")))
                }
                journal.add(JSession(o.optString("title"), list))
            }
        } catch (e: Exception) {
        }
    }

    private fun isOk(e: JEntry): Boolean = e.res == "ok" || e.res == "готово"

    private fun journalView(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        sv.addView(col)
        if (journal.isEmpty()) col.addView(ui.text(tr("Журнал пуст. Здесь появятся результаты конвертаций."), 15f, ui.p.sub, false))
        for (s in journal.reversed()) {
            val head = LinearLayout(this)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = android.view.Gravity.CENTER_VERTICAL
            head.addView(ui.text(s.title + " (" + s.entries.size + ")", 16f, ui.acc, true), lp(0, WRAP, 1f))
            head.addView(ui.btn(tr("Удалить сессию"), false) {
                choose(tr("Удалить сессию?"), listOf(tr("Только записи"), tr("Записи и файлы"), tr("Отмена")), -1) { i ->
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
        col.addView(ui.text(tf("Звук: %s", e.aud), 12f, ui.p.sub, false))
        if (e.path.isNotEmpty()) col.addView(ui.text("→ " + e.path, 12f, ui.p.sub, false))
        val good = isOk(e)
        col.addView(ui.text(if (good) tr("✔ готово") else tr("✖ ошибка"), 12f, if (good) ui.acc else ui.p.danger, true))
        row.addView(col, lp(0, WRAP, 1f))
        return row
    }

    private fun entryDialog(s: JSession, e: JEntry) {
        val shown = if (e.path.isNotEmpty()) e.path else e.out
        val opts = listOf(tr("Открыть файл"), tr("Открыть папку"), tr("Копировать путь"), tr("Удалить запись"), tr("Удалить запись и файл"), tr("Закрыть"))
        choose(e.name, opts, -1) { i ->
            if (i == 0) openRef(e.out, e.isUri, shown)
            if (i == 1) openFolder(e.out, e.isUri, shown)
            if (i == 2) copyPath(shown)
            if (i == 3 || i == 4) {
                removeEntry(s, e, i == 4)
                showTab(1)
            }
        }
    }

    private fun removeEntry(s: JSession, e: JEntry, withFile: Boolean) {
        try {
            if (e.thumb.isNotEmpty()) File(e.thumb).delete()
            if (withFile && e.out.isNotEmpty()) {
                if (e.isUri) {
                    val u = Uri.parse(e.out)
                    if (u.authority == "media") {
                        contentResolver.delete(u, null, null)
                    } else {
                        DocumentsContract.deleteDocument(contentResolver, u)
                    }
                } else {
                    File(e.out).delete()
                }
            }
        } catch (x: Exception) {
        }
        s.entries.remove(e)
        if (s.entries.isEmpty()) journal.remove(s)
        saveJournal()
    }

    private fun openRef(ref: String, isUri: Boolean, path: String) {
        if (ref.isEmpty()) {
            toast(tr("Файла нет (конвертация не удалась)"))
            return
        }
        try {
            var mime = "video/*"
            val lower = path.lowercase(Locale.ROOT)
            for (f in FORMATS) {
                if (lower.endsWith("." + f.ext)) mime = f.mime
            }
            val u: Uri = if (isUri) Uri.parse(ref) else FileProvider.getUriForFile(this, "$packageName.files", File(ref))
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(u, mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (x: Exception) {
            toast(tf("Нет приложения для открытия. Путь: %s", path))
        }
    }

    private fun copyPath(path: String) {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("path", path))
            toast(tr("Путь скопирован"))
        } catch (e: Exception) {
            toast(path)
        }
    }

    private fun showFolderUri(folder: Uri) {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(i)
    }

    private fun openFolder(ref: String, isUri: Boolean, path: String) {
        if (ref.isEmpty()) {
            toast(tr("Файла нет (конвертация не удалась)"))
            return
        }
        var folderId = ""
        var auth = "com.android.externalstorage.documents"
        try {
            if (isUri) {
                val u = Uri.parse(ref)
                if (u.authority == "media") {
                    folderId = "primary:" + path.substringBeforeLast('/', "")
                } else {
                    auth = u.authority ?: auth
                    val id = DocumentsContract.getDocumentId(u)
                    folderId = if (id.contains("/")) id.substringBeforeLast('/') else id.substringBefore(':') + ":"
                }
            } else {
                val prefix = "/storage/emulated/0/"
                val dir = File(ref).parentFile
                val p = if (dir != null) dir.absolutePath + "/" else ""
                if (p.startsWith(prefix)) folderId = "primary:" + p.substring(prefix.length).trimEnd('/')
            }
            if (folderId.isEmpty()) {
                copyPath(path)
                return
            }
            showFolderUri(DocumentsContract.buildDocumentUri(auth, folderId))
        } catch (e: Exception) {
            copyPath(path)
            toast(tf("Не удалось открыть папку. Путь: %s (скопирован)", path))
        }
    }

    private fun openOutFolder() {
        val tree = sp.getString("outTree", "") ?: ""
        try {
            val folder: Uri
            if (tree.isNotEmpty()) {
                val t = Uri.parse(tree)
                folder = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
            } else if (Build.VERSION.SDK_INT >= 29) {
                folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Movies/MediaSwitch")
            } else {
                val p = appOutDir().absolutePath
                val prefix = "/storage/emulated/0/"
                if (!p.startsWith(prefix)) {
                    copyPath(p)
                    return
                }
                folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + p.substring(prefix.length))
            }
            showFolderUri(folder)
        } catch (e: Exception) {
            val shown = outPlaceText()
            copyPath(shown)
            toast(tf("Не удалось открыть папку. Путь: %s (скопирован)", shown))
        }
    }

    private fun colorPicker(title: String, initial: Int, onPick: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initial, hsv)
        dialog(title) { box, d ->
            val preview = TextView(this)
            preview.gravity = android.view.Gravity.CENTER
            preview.setPadding(ui.dp(8), ui.dp(14), ui.dp(8), ui.dp(14))
            preview.textSize = 16f * ui.scale
            val pl = lp(MATCH, WRAP)
            pl.bottomMargin = ui.dp(10)
            box.addView(preview, pl)
            val sbH = SeekBar(this)
            val sbS = SeekBar(this)
            val sbV = SeekBar(this)
            sbH.max = 360
            sbS.max = 100
            sbV.max = 100
            val refresh = {
                val c = Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2]))
                val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                preview.background = ui.shape(c)
                preview.setTextColor(if (lum > 150.0) Color.BLACK else Color.WHITE)
                preview.text = hexOf(c)
            }
            val sync = {
                sbH.progress = hsv[0].toInt()
                sbS.progress = (hsv[1] * 100f).toInt()
                sbV.progress = (hsv[2] * 100f).toInt()
                refresh()
            }
            val avail = Math.min((resources.displayMetrics.widthPixels * 0.9).toInt(), ui.dp(560)) - ui.dp(32)
            val cell = avail / 8 - ui.dp(6)
            for (r in 0 until 5) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                for (k in 0 until 8) {
                    val cc = Color.parseColor(PAL[r * 8 + k])
                    val sw = TextView(this)
                    sw.isFocusable = true
                    sw.isClickable = true
                    sw.background = ui.focusBg(cc)
                    sw.setOnClickListener {
                        Color.colorToHSV(cc, hsv)
                        sync()
                    }
                    val l = lp(cell, cell)
                    l.rightMargin = ui.dp(6)
                    l.bottomMargin = ui.dp(6)
                    row.addView(sw, l)
                }
                box.addView(row, lp(WRAP, WRAP))
            }
            val listener = object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    hsv[0] = sbH.progress.toFloat()
                    hsv[1] = sbS.progress / 100f
                    hsv[2] = sbV.progress / 100f
                    refresh()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
            val names = listOf(tr("Оттенок"), tr("Насыщенность"), tr("Яркость"))
            val bars = listOf(sbH, sbS, sbV)
            for (k in 0 until 3) {
                val b = bars[k]
                b.progressTintList = ColorStateList.valueOf(ui.acc)
                b.thumbTintList = ColorStateList.valueOf(ui.acc)
                b.keyProgressIncrement = 5
                b.setOnSeekBarChangeListener(listener)
                box.addView(ui.text(names[k], 13f, ui.p.sub, false), lp(MATCH, WRAP))
                box.addView(b, lp(MATCH, WRAP))
            }
            val ap = ui.btn(tr("Применить"), true) {
                d.dismiss()
                onPick(Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2])))
            }
            val al = lp(MATCH, WRAP)
            al.topMargin = ui.dp(10)
            al.bottomMargin = ui.dp(6)
            box.addView(ap, al)
            addRow(box, d, tr("Отмена"), false) {}
            sync()
        }
    }

    // ---------------- настройки ----------------

    private fun setLang(code: String) {
        sp.edit().putString("lang", code).apply()
        Lang.apply(code)
        buildUi()
    }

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
        head(tr("Язык"))
        val curL = sp.getString("lang", "") ?: ""
        val langBtns = ArrayList<View>()
        langBtns.add(ui.btn((if (curL.isEmpty()) "● " else "") + tr("Авто (язык системы)"), curL.isEmpty()) { setLang("") })
        for (i in Lang.codes.indices) {
            val code = Lang.codes[i]
            langBtns.add(ui.btn((if (curL == code) "● " else "") + Lang.names[i], curL == code) { setLang(code) })
        }
        hrow(langBtns)
        head(tr("Тема оформления"))
        val curT = sp.getInt("theme", 0)
        hrow(PALETTES.indices.map { i ->
            ui.btn((if (i == curT) "● " else "") + tr(PALETTES[i].name), i == curT) {
                sp.edit().putInt("theme", i).apply()
                buildUi()
            }
        })
        head(tr("Акцентный цвет"))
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
            ui.btn(tr("Палитра…"), true) {
                colorPicker(tr("Выбор цвета"), ui.acc) { c ->
                    sp.edit().putString("accent", hexOf(c)).apply()
                    buildUi()
                }
            },
            ui.btn(tr("Цвет из темы"), false) {
                sp.edit().putString("accent", "").apply()
                buildUi()
            }
        ))
        head(tr("Цвет фона"))
        hrow(listOf(
            ui.btn(tr("Палитра…"), false) {
                colorPicker(tr("Цвет фона"), ui.p.bg) { c ->
                    sp.edit().putString("bgc", hexOf(c)).apply()
                    buildUi()
                }
            },
            ui.btn(tr("Цвет из темы"), false) {
                sp.edit().putString("bgc", "").apply()
                buildUi()
            }
        ))
        head(tr("Размер интерфейса"))
        val scales = listOf(0.85f, 1.0f, 1.25f, 1.5f)
        val sNames = listOf(tr("Мелкий"), tr("Обычный"), tr("Крупный"), tr("Для ТВ"))
        val curS = sp.getFloat("scale", 1.0f)
        hrow(scales.indices.map { i ->
            ui.btn((if (scales[i] == curS) "● " else "") + sNames[i], scales[i] == curS) {
                sp.edit().putFloat("scale", scales[i]).apply()
                buildUi()
            }
        })
        head(tr("Скругление углов"))
        val rads = listOf(0, 8, 12, 20, 32)
        val curR = sp.getInt("radius", 12)
        hrow(rads.map { r ->
            ui.btn((if (r == curR) "● " else "") + r, r == curR) {
                sp.edit().putInt("radius", r).apply()
                buildUi()
            }
        })
        head(tr("Звук в результате"))
        val modes = listOf(tr("Авто: совместимый (AAC)"), tr("Копировать, если возможно"), tr("Всегда стерео AAC"))
        hrow(modes.indices.map { i ->
            ui.btn((if (i == Cfg.amode) "● " else "") + modes[i], i == Cfg.amode) {
                Cfg.amode = i
                sp.edit().putInt("amode", i).apply()
                buildUi()
            }
        })
        col.addView(ui.text(tr("Если в результате нет звука: выберите «Всегда стерео AAC»."), 12f, ui.p.sub, false))
        head(tr("Папка для готовых файлов"))
        col.addView(ui.text(outPlaceText(), 13f, ui.p.sub, false))
        hrow(listOf(
            ui.btn(tr("Выбрать папку…"), false) {
                pickFolder { s ->
                    sp.edit().putString("outTree", s).apply()
                    showTab(2)
                }
            },
            ui.btn(tr("По умолчанию"), false) {
                sp.edit().putString("outTree", "").apply()
                showTab(2)
            },
            ui.btn(tr("Открыть папку"), true) { openOutFolder() }
        ))
        head(tr("О программе"))
        var engine = tr("движок FFmpeg подключён")
        try {
            Class.forName("com.arthenica.ffmpegkit.FFmpegKit")
        } catch (t: Throwable) {
            engine = tr("ВНИМАНИЕ: движок FFmpeg не найден")
        }
        var ver = ""
        try {
            ver = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
        }
        col.addView(ui.text("MediaSwitch $ver · $engine", 13f, ui.p.text, false))
        col.addView(ui.text(tr("Пульт: стрелки и OK. Геймпад: A — нажать, Y — добавить файлы, Start — конвертировать, L1/R1 — вкладки."), 13f, ui.p.sub, false))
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
