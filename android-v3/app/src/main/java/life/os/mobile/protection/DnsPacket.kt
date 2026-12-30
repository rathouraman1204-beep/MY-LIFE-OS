package life.os.mobile.protection

/** Minimal IPv4/UDP/DNS handling for the local filter. */
object DnsPacket {
    class Query(val source: ByteArray, val dest: ByteArray, val port: Int, val dns: ByteArray, val host: String, val questionEnd: Int)

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xff
    private fun u16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun put16(b: ByteArray, i: Int, v: Int) { b[i] = (v shr 8).toByte(); b[i + 1] = v.toByte() }

    fun parse(p: ByteArray, len: Int): Query? {
        if (len < 40 || u8(p, 0) shr 4 != 4 || u8(p, 9) != 17) return null
        val ihl = (u8(p, 0) and 0xf) * 4
        if (ihl < 20 || len < ihl + 20 || u16(p, ihl + 2) != 53) return null
        val end = ihl + u16(p, ihl + 4)
        if (end > len || end - ihl < 20) return null
        val dns = p.copyOfRange(ihl + 8, end)
        val (host, qEnd) = question(dns) ?: return null
        return Query(p.copyOfRange(12, 16), p.copyOfRange(16, 20), u16(p, ihl), dns, host, qEnd)
    }

    fun question(d: ByteArray): Pair<String, Int>? {
        if (d.size < 17 || u8(d, 2) and 0x80 != 0 || u16(d, 4) != 1) return null
        var i = 12
        val sb = StringBuilder()
        while (true) {
            if (i >= d.size) return null
            val n = u8(d, i++)
            if (n == 0) break
            if (n > 63 || i + n > d.size || sb.length > 255) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (k in 0 until n) sb.append(u8(d, i + k).toChar().lowercaseChar())
            i += n
        }
        return if (i + 4 <= d.size) sb.toString() to i + 4 else null
    }

    /** An empty answer: 3 = no such domain, 2 = server failure. */
    fun refuse(q: Query, code: Int): ByteArray {
        val r = q.dns.copyOf(q.questionEnd)
        r[2] = (0x80 or (u8(q.dns, 2) and 0x79)).toByte()
        r[3] = (0x80 or code).toByte()
        for (i in 6..11) r[i] = 0
        return r
    }

    fun wrap(q: Query, dns: ByteArray): ByteArray {
        val p = ByteArray(28 + dns.size)
        p[0] = 0x45; put16(p, 2, p.size); p[6] = 0x40; p[8] = 64; p[9] = 17
        q.dest.copyInto(p, 12); q.source.copyInto(p, 16)
        var sum = 0
        for (i in 0 until 20 step 2) sum += u16(p, i)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        put16(p, 10, sum.inv() and 0xffff)
        put16(p, 20, 53); put16(p, 22, q.port); put16(p, 24, 8 + dns.size)
        dns.copyInto(p, 28)
        return p
    }

    fun probe(name: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0x41, 0x4d, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        name.split('.').forEach { out.write(it.length); out.write(it.toByteArray()) }
        out.write(byteArrayOf(0, 0, 1, 0, 1))
        return out.toByteArray()
    }
}
