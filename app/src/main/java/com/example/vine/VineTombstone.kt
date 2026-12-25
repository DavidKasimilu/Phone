package com.example.vine

/**
 * Reads the few parts of Android's native crash record (tombstone.proto) that name the cause:
 * the signal, the abort message and the stack of the thread that died.
 */
object VineTombstone {
    private class Field(val number: Int, val value: Long, val bytes: ByteArray?) {
        val text: String get() = bytes?.let { String(it) } ?: ""
    }

    private fun fields(data: ByteArray): List<Field> {
        val out = ArrayList<Field>()
        var pos = 0

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt()
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return result
        }

        while (pos < data.size) {
            val key = varint()
            val number = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> out.add(Field(number, varint(), null))
                1 -> pos += 8
                2 -> {
                    val length = varint()
                    if (length < 0 || length > data.size - pos) return out
                    out.add(Field(number, 0, data.copyOfRange(pos, pos + length.toInt())))
                    pos += length.toInt()
                }
                5 -> pos += 4
                else -> return out
            }
        }
        return out
    }

    private fun List<Field>.first(number: Int) = firstOrNull { it.number == number }

    fun describe(data: ByteArray): String {
        val top = fields(data)
        val out = StringBuilder()
        top.first(10)?.bytes?.let { raw ->
            val signal = fields(raw)
            out.append("signal ").append(signal.first(2)?.text).append(' ')
                .append(signal.first(4)?.text).append('\n')
        }
        top.first(14)?.let { out.append("abort message: ").append(it.text.take(1500)).append('\n') }
        top.filter { it.number == 15 }.forEach { cause ->
            fields(cause.bytes ?: return@forEach).first(1)?.let { out.append("cause: ").append(it.text).append('\n') }
        }

        val tid = top.first(6)?.value ?: return out.toString()
        for (entry in top.filter { it.number == 16 }) {
            // A map entry: 1 = thread id, 2 = the thread
            val pair = fields(entry.bytes ?: continue)
            if (pair.first(1)?.value != tid) continue
            val thread = fields(pair.first(2)?.bytes ?: continue)
            out.append("thread ").append(thread.first(2)?.text).append('\n')
            thread.filter { it.number == 4 }.take(32).forEachIndexed { i, frame ->
                val f = fields(frame.bytes ?: return@forEachIndexed)
                out.append('#').append(i).append(' ')
                    .append(f.first(6)?.text?.substringAfterLast('/'))
                    .append(" +0x").append(java.lang.Long.toHexString(f.first(1)?.value ?: 0))
                f.first(4)?.let { out.append(' ').append(it.text.take(160)) }
                out.append('\n')
            }
        }
        return out.toString()
    }
}
