package io.github.temenossavant.lattice.core.emv

/** Minimal BER-TLV parser for EMV responses. */
data class Tlv(val tag: Int, val value: ByteArray, val children: List<Tlv>) {
    val isConstructed: Boolean get() = isConstructed(tag)

    /** Depth-first search for the first occurrence of [tag]. */
    fun find(tag: Int): Tlv? {
        if (this.tag == tag) return this
        for (c in children) c.find(tag)?.let { return it }
        return null
    }

    fun findAll(tag: Int): List<Tlv> = buildList {
        if (this@Tlv.tag == tag) add(this@Tlv)
        children.forEach { addAll(it.findAll(tag)) }
    }

    override fun equals(other: Any?) = other is Tlv && tag == other.tag && value.contentEquals(other.value)
    override fun hashCode() = 31 * tag + value.contentHashCode()

    companion object {
        private fun isConstructed(tag: Int): Boolean {
            var first = tag
            while (first > 0xFF) first = first ushr 8
            return first and 0x20 != 0
        }

        /** Parses a sequence of TLVs. Lenient: stops at padding (00/FF) or truncated data. */
        fun parse(data: ByteArray, from: Int = 0, to: Int = data.size, depth: Int = 0): List<Tlv> {
            val out = mutableListOf<Tlv>()
            var i = from
            while (i < to) {
                val b0 = data[i].toInt() and 0xFF
                if (b0 == 0x00 || b0 == 0xFF) { i++; continue }
                var tag = b0
                i++
                if (b0 and 0x1F == 0x1F) {
                    do {
                        if (i >= to) return out
                        val b = data[i++].toInt() and 0xFF
                        tag = (tag shl 8) or b
                    } while (b and 0x80 != 0 && tag <= 0xFFFFFF)
                }
                if (i >= to) return out
                var len = data[i++].toInt() and 0xFF
                if (len and 0x80 != 0) {
                    val n = len and 0x7F
                    if (n !in 1..3 || i + n > to) return out
                    len = 0
                    repeat(n) { len = (len shl 8) or (data[i++].toInt() and 0xFF) }
                }
                if (len < 0 || i + len > to) return out
                val value = data.copyOfRange(i, i + len)
                val children = if (isConstructed(tag) && depth < 8) parse(data, i, i + len, depth + 1) else emptyList()
                out += Tlv(tag, value, children)
                i += len
            }
            return out
        }

        fun findIn(list: List<Tlv>, tag: Int): Tlv? {
            for (t in list) t.find(tag)?.let { return it }
            return null
        }
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

internal fun String.hexToBytes(): ByteArray {
    val s = filterNot(Char::isWhitespace)
    require(s.length % 2 == 0)
    return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
