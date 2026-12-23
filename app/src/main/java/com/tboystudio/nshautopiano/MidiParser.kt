package com.tboystudio.nshautopiano

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import kotlin.math.abs

data class NoteEvent(
    val timeSec: Double,
    val midi: Int
)

data class ParsedSong(
    val title: String,
    val notes: List<NoteEvent>,
    val durationSec: Double,
    val suggestedTranspose: Int
)

object MusicEngine {
    private val NATURAL_PCS = setOf(0, 2, 4, 5, 7, 9, 11)
    private val JIANPU_BASE = mapOf(
        '1' to 60, '2' to 62, '3' to 64, '4' to 65, '5' to 67, '6' to 69, '7' to 71
    )
    private val KEY_TO_MIDI = mapOf(
        'z' to 48, 'x' to 50, 'c' to 52, 'v' to 53, 'b' to 55, 'n' to 57, 'm' to 59,
        'a' to 60, 's' to 62, 'd' to 64, 'f' to 65, 'g' to 67, 'h' to 69, 'j' to 71,
        'q' to 72, 'w' to 74, 'e' to 76, 'r' to 77, 't' to 79, 'y' to 81, 'u' to 83
    )

    // Vị trí X chuẩn hóa (0.0 .. 1.0) theo 7 cột tự nhiên (Đô, Rê, Mi, Fa, Sol, La, Si)
    // Các nốt thăng (chấm xanh) nằm chính giữa 2 nốt tự nhiên lân cận (giống hệt ảnh game Nghịch Thủy Hàn)
    val CHROMATIC_X_RATIO = doubleArrayOf(
        0.0 / 6.0,   // C  (0)
        0.5 / 6.0,   // C# (1)
        1.0 / 6.0,   // D  (2)
        1.5 / 6.0,   // D# (3)
        2.0 / 6.0,   // E  (4)
        3.0 / 6.0,   // F  (5)
        3.5 / 6.0,   // F# (6)
        4.0 / 6.0,   // G  (7)
        4.5 / 6.0,   // G# (8)
        5.0 / 6.0,   // A  (9)
        5.5 / 6.0,   // A# (10)
        6.0 / 6.0    // B  (11)
    )

    fun isNatural(midi: Int): Boolean = (midi % 12) in NATURAL_PCS

    fun roundToNatural21(midi: Int): Int {
        return if (isNatural(midi)) midi else midi - 1
    }

    fun foldToRange(midi: Int, low: Int = 48, high: Int = 83): Int {
        var m = midi
        while (m < low) m += 12
        while (m > high) m -= 12
        return m
    }

    fun suggestBestTranspose(midis: List<Int>): Int {
        if (midis.isEmpty()) return 0
        var bestShift = 0
        var bestScore = Int.MIN_VALUE
        for (shift in -12..12) {
            var score = 0
            for (m in midis) {
                val nm = m + shift
                if (nm in 48..83) score += 6
                else if (nm > 83) score -= 10
                else score -= 3
                if ((nm % 12) in NATURAL_PCS) score += 3
            }
            if (score > bestScore || (score == bestScore && abs(shift) < abs(bestShift))) {
                bestScore = score
                bestShift = shift
            }
        }
        return bestShift
    }

    fun parseMidi(bytes: ByteArray, title: String): ParsedSong {
        val dis = DataInputStream(ByteArrayInputStream(bytes))
        val headerTag = ByteArray(4)
        dis.readFully(headerTag)
        require(String(headerTag) == "MThd") { "File không đúng định dạng MIDI" }

        val headerLen = dis.readInt()
        /* val format = */ dis.readUnsignedShort()
        val numTracks = dis.readUnsignedShort()
        val division = dis.readUnsignedShort()
        if (headerLen > 6) dis.skipBytes(headerLen - 6)

        val ticksPerBeat = if ((division and 0x8000) == 0) division else 480

        data class RawTickNote(val tick: Long, val midi: Int)
        val rawNotes = mutableListOf<RawTickNote>()
        val tempoChanges = mutableListOf(0L to 500_000L) // mặc định 120 BPM

        for (t in 0 until numTracks) {
            val tag = ByteArray(4)
            if (dis.read(tag) < 4) break
            val trackLen = dis.readInt()
            val trackBytes = ByteArray(trackLen)
            dis.readFully(trackBytes)
            if (String(tag) != "MTrk") continue

            var pos = 0
            var absTick = 0L
            var runningStatus = 0

            fun readVarLen(): Long {
                var value = 0L
                while (pos < trackBytes.size) {
                    val b = trackBytes[pos++].toInt() and 0xFF
                    value = (value shl 7) or (b and 0x7F).toLong()
                    if ((b and 0x80) == 0) break
                }
                return value
            }

            while (pos < trackBytes.size) {
                absTick += readVarLen()
                if (pos >= trackBytes.size) break
                var status = trackBytes[pos].toInt() and 0xFF
                if (status < 0x80) {
                    status = runningStatus
                } else {
                    pos++
                    if (status < 0xF0) runningStatus = status
                }

                when {
                    status == 0xFF -> {
                        if (pos >= trackBytes.size) break
                        val metaType = trackBytes[pos++].toInt() and 0xFF
                        val len = readVarLen().toInt()
                        if (metaType == 0x51 && len == 3 && pos + 2 < trackBytes.size) {
                            val usPerBeat = ((trackBytes[pos].toInt() and 0xFF) shl 16) or
                                ((trackBytes[pos + 1].toInt() and 0xFF) shl 8) or
                                (trackBytes[pos + 2].toInt() and 0xFF)
                            tempoChanges.add(absTick to usPerBeat.toLong())
                        }
                        pos += len
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        val len = readVarLen().toInt()
                        pos += len
                    }
                    (status and 0xF0) == 0x90 -> {
                        if (pos + 1 >= trackBytes.size) break
                        val note = trackBytes[pos++].toInt() and 0x7F
                        val vel = trackBytes[pos++].toInt() and 0x7F
                        val channel = status and 0x0F
                        if (vel > 0 && channel != 9) {
                            rawNotes.add(RawTickNote(absTick, note))
                        }
                    }
                    (status and 0xF0) in listOf(0x80, 0xA0, 0xB0, 0xE0) -> {
                        pos += 2
                    }
                    (status and 0xF0) in listOf(0xC0, 0xD0) -> {
                        pos += 1
                    }
                    else -> break
                }
            }
        }

        tempoChanges.sortBy { it.first }
        val dedupTempo = mutableListOf<Pair<Long, Long>>()
        for (tc in tempoChanges) {
            if (dedupTempo.isNotEmpty() && dedupTempo.last().first == tc.first) {
                dedupTempo[dedupTempo.lastIndex] = tc
            } else {
                dedupTempo.add(tc)
            }
        }

        fun tickToSec(targetTick: Long): Double {
            var elapsed = 0.0
            var prevTick = 0L
            var prevTempo = dedupTempo.first().second
            for (i in 1 until dedupTempo.size) {
                val (t, tempo) = dedupTempo[i]
                if (targetTick <= t) break
                elapsed += ((t - prevTick).toDouble() / ticksPerBeat) * (prevTempo / 1_000_000.0)
                prevTick = t
                prevTempo = tempo
            }
            elapsed += ((targetTick - prevTick).toDouble() / ticksPerBeat) * (prevTempo / 1_000_000.0)
            return elapsed
        }

        var events = rawNotes
            .map { NoteEvent(tickToSec(it.tick), it.midi) }
            .sortedWith(compareBy({ it.timeSec }, { it.midi }))

        if (events.isNotEmpty()) {
            val offset = maxOf(0.0, events.first().timeSec - 0.15)
            if (offset > 0) {
                events = events.map { it.copy(timeSec = it.timeSec - offset) }
            }
        }

        val dur = if (events.isNotEmpty()) events.last().timeSec + 0.5 else 0.0
        val bestTr = suggestBestTranspose(events.map { it.midi })
        return ParsedSong(title, events, dur, bestTr)
    }

    private fun parseSingleToken(tokRaw: String): Int? {
        val tok = tokRaw.trim()
        if (tok.isEmpty()) return null

        // Tên nốt chuẩn: C4, F#5, Bb3
        val noteRegex = Regex("""^([A-Ga-g])([#b]?)(-?\d)$""")
        noteRegex.matchEntire(tok)?.let { m ->
            val letter = m.groupValues[1].uppercase()[0]
            val acc = m.groupValues[2]
            val oct = m.groupValues[3].toInt()
            var pc = when (letter) {
                'C' -> 0; 'D' -> 2; 'E' -> 4; 'F' -> 5; 'G' -> 7; 'A' -> 9; else -> 11
            }
            if (acc == "#") pc += 1 else if (acc == "b") pc -= 1
            return (oct + 1) * 12 + pc
        }

        // Phím game: Q, Q#, A, Z...
        val keyRegex = Regex("""^([qwertuyasdfghjzxcvbnm])([#b]?)$""", RegexOption.IGNORE_CASE)
        keyRegex.matchEntire(tok)?.let { m ->
            val ch = m.groupValues[1].lowercase()[0]
            val acc = m.groupValues[2]
            var midi = KEY_TO_MIDI[ch] ?: return null
            if (acc == "#") midi += 1 else if (acc == "b") midi -= 1
            return midi
        }

        // Số Cổ Phổ: 1..7, 1', +1, 1., -1, 4#
        val jianpuRegex = Regex("""^([+\-]?)([1-7])([#b]?)(['.]*)$""")
        jianpuRegex.matchEntire(tok)?.let { m ->
            val prefix = m.groupValues[1]
            val num = m.groupValues[2][0]
            val acc = m.groupValues[3]
            val suffix = m.groupValues[4]
            var midi = JIANPU_BASE[num] ?: return null
            if (prefix == "+" || suffix.contains("'")) {
                val shift = if (suffix.contains("'")) suffix.count { it == '\'' } else 1
                midi += 12 * shift
            } else if (prefix == "-" || suffix.contains(".")) {
                val shift = if (suffix.contains(".")) suffix.count { it == '.' } else 1
                midi -= 12 * shift
            }
            if (acc == "#") midi += 1 else if (acc == "b") midi -= 1
            return midi
        }

        return null
    }

    fun parseTextSheet(text: String, bpm: Int = 110, title: String = "Sheet Nhạc"): ParsedSong {
        val safeBpm = bpm.coerceIn(30, 320)
        val stepSec = 60.0 / safeBpm

        val cleanText = text.lines()
            .filter { !it.trim().startsWith("#") }
            .joinToString(" ") { it.replace(Regex("//.*$"), "") }

        val tokenRegex = Regex("""\([^)]+\)|\[[^\]]+\]|[^\s,|/]+""")
        val events = mutableListOf<NoteEvent>()
        var curT = 0.2

        for (match in tokenRegex.findAll(cleanText)) {
            val tok = match.value.trim()
            if (tok.isEmpty()) continue
            if (tok in listOf("-", "_", "~", "0", ".")) {
                curT += stepSec
                continue
            }

            if ((tok.startsWith("(") && tok.endsWith(")")) || (tok.startsWith("[") && tok.endsWith("]"))) {
                val inner = tok.substring(1, tok.length - 1).trim()
                var parts = inner.split(Regex("""[\s+]+""")).filter { it.isNotBlank() }
                if (parts.size == 1 && parts[0].length > 1 && parseSingleToken(parts[0]) == null) {
                    parts = parts[0].map { it.toString() }
                }
                val chord = parts.mapNotNull { parseSingleToken(it) }
                if (chord.isNotEmpty()) {
                    chord.forEach { events.add(NoteEvent(curT, it)) }
                    curT += stepSec
                }
                continue
            }

            // Hỗ trợ định dạng Genshin Dot-Notation: E....R..T..VA
            val genshinDotRegex = Regex("""^[qwertuyasdfghjzxcvbnm.]+$""", RegexOption.IGNORE_CASE)
            if (genshinDotRegex.matches(tok) && (tok.contains(".") || (tok.length > 1 && parseSingleToken(tok) == null))) {
                val dotStep = stepSec * 0.5
                val subRegex = Regex("""[qwertuyasdfghjzxcvbnm]+|\.""", RegexOption.IGNORE_CASE)
                for (sub in subRegex.findAll(tok)) {
                    val part = sub.value
                    if (part == ".") {
                        curT += dotStep
                    } else {
                        val chord = part.mapNotNull { parseSingleToken(it.toString()) }
                        chord.forEach { events.add(NoteEvent(curT, it)) }
                        curT += dotStep
                    }
                }
                continue
            }

            val m = parseSingleToken(tok)
            if (m != null) {
                events.add(NoteEvent(curT, m))
                curT += stepSec
            }
        }

        val dur = if (events.isNotEmpty()) events.last().timeSec + stepSec else 0.0
        val bestTr = suggestBestTranspose(events.map { it.midi })
        return ParsedSong(title, events, dur, bestTr)
    }
}
