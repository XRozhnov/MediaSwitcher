package com.mediaswitch.app

import android.net.Uri
import com.arthenica.ffmpegkit.FFprobeKit
import org.json.JSONObject
import java.util.Locale

class Trk(val codec: String, val lang: String, val title: String, var bytes: Long, val ch: Int, val def: Boolean)

class Vid(val codec: String, val w: Int, val h: Int, val fps: Double, var bytes: Long)

class Info(val duration: Double, val size: Long, val video: Vid?, val audio: List<Trk>, val subs: List<Trk>)

class Fmt(
    val titleRu: String,
    val short: String,
    val ext: String,
    val mime: String,
    val kind: String,
    val hasVideo: Boolean,
    val aOk: Set<String>?,
    val aEnc: List<String>,
    val aBps: Double,
    val sub: String?
) {
    val title: String
        get() = tr(titleRu)
}

class Item(val id: String, val uri: Uri, val name: String, val info: Info) {
    var audio: Int = 0
    var sub: Int = -1
    var fmt: Int = 0
    var tree: String = ""
    var pos: Int = 10
    var trimStart: Double = 0.0
    var trimEnd: Double = 0.0
    var stCode: Int = 0
    var pct: Int = 0
    var outPath: String = ""
    var outRef: String = ""
    var outIsUri: Boolean = false
    var err: String = ""
    var thumb: String = ""
}

class JEntry(
    var name: String,
    var out: String,
    var isUri: Boolean,
    var fmt: String,
    var oldB: Long,
    var newB: Long,
    var aud: String,
    var res: String,
    var time: String,
    var thumb: String,
    var path: String = ""
)

class JSession(var title: String, val entries: MutableList<JEntry>)

private val AAC: List<String> = listOf("-c:a", "aac", "-b:a", "320k")
private val PCM: List<String> = listOf("-c:a", "pcm_s16le")
private val STD: Set<String> = setOf("aac", "mp3", "ac3", "eac3")
private val SAFE: Set<String> = setOf("aac", "mp3")

// aOk: null = копировать любой звук; пустое множество = всегда перекодировать.
// aBps: -1 = PCM, -2 = FLAC, иначе битрейт перекодирования.
val FORMATS: List<Fmt> = listOf(
    Fmt("MP4 · видео без перекодирования", "MP4", "mp4", "video/mp4", "copy", true, STD, AAC, 320000.0, "mov_text"),
    Fmt("MKV · всё без перекодирования", "MKV", "mkv", "video/x-matroska", "copy", true, null, AAC, 320000.0, "copy"),
    Fmt("MOV · видео без перекодирования", "MOV", "mov", "video/quicktime", "copy", true, setOf("aac"), AAC, 320000.0, "mov_text"),
    Fmt("MOV · звук PCM без потерь (для монтажа)", "MOV PCM", "mov", "video/quicktime", "copy", true, emptySet(), PCM, -1.0, null),
    Fmt("AVI · видео без перекодирования", "AVI", "avi", "video/x-msvideo", "copy", true, setOf("ac3", "mp3"), listOf("-c:a", "ac3", "-b:a", "448k"), 448000.0, null),
    Fmt("TS · без перекодирования", "TS", "ts", "video/mp2t", "copy", true, STD, AAC, 320000.0, null),
    Fmt("MOV · ProRes 422 HQ (для монтажа, большой)", "ProRes", "mov", "video/quicktime", "prores", true, emptySet(), PCM, -1.0, null),
    Fmt("Только звук · WAV", "WAV", "wav", "audio/x-wav", "audio", false, emptySet(), PCM, -1.0, null),
    Fmt("Только звук · FLAC", "FLAC", "flac", "audio/flac", "audio", false, emptySet(), listOf("-c:a", "flac"), -2.0, null),
    Fmt("Только звук · M4A (AAC)", "M4A", "m4a", "audio/mp4", "audio", false, setOf("aac"), AAC, 320000.0, null)
)

val TEXT_SUBS: Set<String> = setOf("subrip", "ass", "ssa", "mov_text", "webvtt", "text", "srt")

fun hs(n: Long): String {
    var v = n.toDouble()
    val u = tr("Б|КБ|МБ|ГБ|ТБ").split("|")
    var i = 0
    while (v >= 1024.0 && i < 4) {
        v /= 1024.0
        i++
    }
    return if (i == 0) "${v.toLong()} ${u[0]}" else String.format(Locale.US, "%.2f %s", v, u[i])
}

fun hms(t: Double): String {
    val s = t.toInt()
    return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

fun aLabel(i: Int, t: Trk): String {
    val ch = when (t.ch) {
        1 -> tr("моно")
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${t.ch}ch"
    }
    val lang = if (t.lang.isEmpty()) "??" else t.lang
    val title = if (t.title.isEmpty()) tr("без названия") else t.title
    return "${i + 1}. $lang · ${t.codec.uppercase(Locale.ROOT)} $ch · $title"
}

fun sLabel(i: Int, t: Trk): String {
    val lang = if (t.lang.isEmpty()) "??" else t.lang
    val title = if (t.title.isEmpty()) tr("без названия") else t.title
    return "${i + 1}. $lang · ${t.codec} · $title"
}

fun defaultAudio(info: Info): Int {
    if (info.audio.isEmpty()) return -1
    for (i in info.audio.indices) {
        if (info.audio[i].def) return i
    }
    return 0
}

fun audioCopy(f: Fmt, t: Trk): Boolean {
    if (Cfg.amode == 2) return false
    val ok = f.aOk ?: return true
    if (!ok.contains(t.codec)) return false
    return Cfg.amode == 1 || SAFE.contains(t.codec)
}

fun subIdx(m: Item, f: Fmt): List<Int> {
    val s = f.sub ?: return emptyList()
    if (m.sub == -1) return emptyList()
    val subs = m.info.subs
    val cand = ArrayList<Int>()
    if (m.sub == -2) {
        for (i in subs.indices) cand.add(i)
    } else if (m.sub >= 0 && m.sub < subs.size) {
        cand.add(m.sub)
    }
    val res = ArrayList<Int>()
    for (i in cand) {
        if (s == "copy" || TEXT_SUBS.contains(subs[i].codec)) res.add(i)
    }
    return res
}

fun effDur(m: Item): Double {
    val d = m.info.duration
    val e = if (m.trimEnd > 0.0 && m.trimEnd < d) m.trimEnd else d
    val r = e - m.trimStart
    return if (r > 0.0) r else d
}

fun parseTime(s: String): Double? {
    val t = s.trim().replace(',', '.')
    if (t.isEmpty()) return null
    try {
        var v = 0.0
        for (x in t.split(":")) v = v * 60.0 + x.toDouble()
        return v
    } catch (e: Exception) {
        return null
    }
}

fun estimate(m: Item): Long {
    val f = FORMATS[m.fmt]
    val info = m.info
    val d = info.duration
    val v = info.video
    var total = 0.0
    if (v != null && f.hasVideo) {
        if (f.kind == "prores") {
            val px = v.w.toDouble() * v.h.toDouble() * v.fps
            total += px / (1920.0 * 1080.0 * 24.0) * 176e6 / 8.0 * d
        } else {
            total += v.bytes.toDouble()
        }
    }
    if (m.audio >= 0 && m.audio < info.audio.size) {
        val a = info.audio[m.audio]
        if (audioCopy(f, a)) {
            total += a.bytes.toDouble()
        } else {
            val bps: Double = if (f.aBps == -1.0) {
                a.ch * 48000.0 * 16.0
            } else if (f.aBps == -2.0) {
                a.ch * 48000.0 * 16.0 * 0.6
            } else {
                f.aBps
            }
            total += bps * d / 8.0
        }
    }
    if (subIdx(m, f).isNotEmpty()) total += 51200.0
    if (d > 0.0) total = total * effDur(m) / d
    return total.toLong()
}

fun buildArgs(inp: String, m: Item, out: String): Array<String> {
    val f = FORMATS[m.fmt]
    val info = m.info
    val a = ArrayList<String>()
    a.add("-y")
    if (m.trimStart > 0.0) {
        a.add("-ss")
        a.add(String.format(Locale.US, "%.3f", m.trimStart))
    }
    a.add("-i")
    a.add(inp)
    val v = info.video
    if (!f.hasVideo) {
        a.add("-vn")
    } else if (v != null) {
        a.add("-map")
        a.add("0:v:0")
        if (f.kind == "prores") {
            a.addAll(listOf("-c:v", "prores_ks", "-profile:v", "3", "-pix_fmt", "yuv422p10le"))
        } else {
            a.addAll(listOf("-c:v", "copy"))
            if (v.codec == "hevc" && (f.ext == "mp4" || f.ext == "mov")) a.addAll(listOf("-tag:v", "hvc1"))
        }
    }
    if (m.audio >= 0 && m.audio < info.audio.size) {
        val t = info.audio[m.audio]
        a.add("-map")
        a.add("0:a:" + m.audio)
        if (audioCopy(f, t)) {
            a.addAll(listOf("-c:a", "copy"))
        } else {
            a.addAll(f.aEnc)
            if (Cfg.amode == 2) a.addAll(listOf("-ac", "2"))
        }
        a.addAll(listOf("-disposition:a:0", "default"))
    }
    val subs = subIdx(m, f)
    for (i in subs) {
        a.add("-map")
        a.add("0:s:" + i)
    }
    val sc = f.sub
    if (subs.isNotEmpty() && sc != null) {
        a.add("-c:s")
        a.add(sc)
    }
    a.addAll(listOf("-map_metadata", "0"))
    if (m.trimStart > 0.0 || m.trimEnd > 0.0) {
        a.addAll(listOf("-avoid_negative_ts", "make_zero"))
        if (m.trimEnd > 0.0) {
            a.add("-t")
            a.add(String.format(Locale.US, "%.3f", effDur(m)))
        }
    }
    a.add(out)
    return a.toTypedArray()
}

object Probe {
    private fun tag(o: JSONObject?, key: String): String {
        if (o == null) return ""
        val ks = o.keys()
        while (ks.hasNext()) {
            val k = ks.next()
            if (k.lowercase(Locale.ROOT) == key) return o.optString(k, "")
        }
        return ""
    }

    private fun fps(s: String): Double {
        try {
            val p = s.split("/")
            val a = p[0].toDouble()
            val b = if (p.size > 1) p[1].toDouble() else 1.0
            if (b != 0.0 && a / b > 0.0) return a / b
        } catch (e: Exception) {
        }
        return 24.0
    }

    fun run(arg: String, sizeFallback: Long): Info? {
        val out: String? = try {
            FFprobeKit.executeWithArguments(arrayOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams", arg)).output
        } catch (e: Exception) {
            null
        }
        if (out == null) return null
        return try {
            parse(out, sizeFallback)
        } catch (e: Exception) {
            null
        }
    }

    private fun parse(text: String, sizeFallback: Long): Info? {
        val j = JSONObject(text)
        val fm = j.optJSONObject("format")
        val dur: Double = fm?.optString("duration", "0")?.toDoubleOrNull() ?: 0.0
        var size: Long = fm?.optString("size", "0")?.toLongOrNull() ?: 0L
        if (size <= 0L) size = sizeFallback
        val st = j.optJSONArray("streams") ?: return null
        var video: Vid? = null
        val audio = ArrayList<Trk>()
        val subs = ArrayList<Trk>()
        for (n in 0 until st.length()) {
            val s2 = st.optJSONObject(n) ?: continue
            val type = s2.optString("codec_type", "")
            val tags = s2.optJSONObject("tags")
            val disp = s2.optJSONObject("disposition")
            var b = -1L
            val nb = tag(tags, "number_of_bytes").toLongOrNull()
            if (nb != null) {
                b = nb
            } else {
                val br = s2.optString("bit_rate", "").toDoubleOrNull()
                if (br != null) {
                    b = (br * dur / 8.0).toLong()
                } else {
                    val bps = tag(tags, "bps").toDoubleOrNull()
                    if (bps != null) b = (bps * dur / 8.0).toLong()
                }
            }
            val codec = s2.optString("codec_name", "?")
            val lang = tag(tags, "language")
            val title = tag(tags, "title")
            if (type == "video") {
                val pic = (disp?.optInt("attached_pic", 0) ?: 0) == 1
                if (video == null && !pic) {
                    video = Vid(codec, s2.optInt("width", 1920), s2.optInt("height", 1080), fps(s2.optString("avg_frame_rate", "0/1")), b)
                }
            } else if (type == "audio") {
                audio.add(Trk(codec, lang, title, b, s2.optInt("channels", 2), (disp?.optInt("default", 0) ?: 0) == 1))
            } else if (type == "subtitle") {
                subs.add(Trk(codec, lang, title, if (b < 0L) 0L else b, 0, false))
            }
        }
        val v = video
        var known = 0L
        if (v != null && v.bytes >= 0L) known += v.bytes
        for (a in audio) {
            if (a.bytes >= 0L) known += a.bytes
        }
        val rem: Long = if (size - known > 0L) size - known else 0L
        var w = 0.0
        if (v != null && v.bytes < 0L) w += 50.0
        for (a in audio) {
            if (a.bytes < 0L) w += 1.0
        }
        if (w > 0.0) {
            if (v != null && v.bytes < 0L) v.bytes = (rem * 50.0 / w).toLong()
            for (a in audio) {
                if (a.bytes < 0L) a.bytes = (rem * 1.0 / w).toLong()
            }
        }
        if (v == null && audio.isEmpty()) return null
        return Info(dur, size, v, audio, subs)
    }
}
