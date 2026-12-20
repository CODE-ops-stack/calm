package `in`.swatantra.focus.network

/**
 * Pure Kotlin IPv4/IPv6 + UDP/DNS packet codec with strict bounds validation.
 * Zero android.* imports so all edge cases are covered in fast JVM JUnit tests.
 */
object DnsPacketCodec {

    val VIRTUAL_IPV4_DNS: ByteArray = byteArrayOf(198.toByte(), 18, 0, 2)
    val VIRTUAL_IPV6_DNS: ByteArray = byteArrayOf(
        0xFD.toByte(), 0x00, 0x00, 0x01, 0xFD.toByte(), 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02
    )

    data class UdpDnsPacket(
        val isIpv6: Boolean,
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsPayload: ByteArray,
    )

    data class DnsQuery(
        val id: Int,
        val rd: Boolean,
        val qname: String,
        val qtype: Int,
        val qclass: Int,
        val questionBytes: ByteArray,
    )

    fun parseIpUdpDnsPacket(buf: ByteArray, len: Int): UdpDnsPacket? {
        if (len < 1 || len > buf.size) return null
        val version = (buf[0].toInt() and 0xFF) ushr 4
        return when (version) {
            4 -> parseIpv4UdpDns(buf, len)
            6 -> parseIpv6UdpDns(buf, len)
            else -> null
        }
    }

    private fun parseIpv4UdpDns(buf: ByteArray, len: Int): UdpDnsPacket? {
        if (len < 28) return null
        val ihl = (buf[0].toInt() and 0x0F) * 4
        if (ihl < 20 || ihl + 8 > len) return null
        val totalLen = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
        if (totalLen != len || totalLen < ihl + 8) return null
        if ((buf[9].toInt() and 0xFF) != 17) return null // UDP only
        val fragFlags = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
        if ((fragFlags and 0x3FFF) != 0) return null // reject fragments

        val srcIp = buf.copyOfRange(12, 16)
        val dstIp = buf.copyOfRange(16, 20)
        if (!dstIp.contentEquals(VIRTUAL_IPV4_DNS)) return null

        return extractUdp(false, srcIp, dstIp, buf, ihl, len)
    }

    private fun parseIpv6UdpDns(buf: ByteArray, len: Int): UdpDnsPacket? {
        if (len < 48) return null
        val payloadLen = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
        if (40 + payloadLen != len || payloadLen < 8) return null
        if ((buf[6].toInt() and 0xFF) != 17) return null // Next Header = UDP

        val srcIp = buf.copyOfRange(8, 24)
        val dstIp = buf.copyOfRange(24, 40)
        if (!dstIp.contentEquals(VIRTUAL_IPV6_DNS)) return null

        return extractUdp(true, srcIp, dstIp, buf, 40, len)
    }

    private fun extractUdp(
        isIpv6: Boolean,
        srcIp: ByteArray,
        dstIp: ByteArray,
        buf: ByteArray,
        udpOffset: Int,
        totalLen: Int,
    ): UdpDnsPacket? {
        if (udpOffset + 8 > totalLen) return null
        val srcPort = ((buf[udpOffset].toInt() and 0xFF) shl 8) or (buf[udpOffset + 1].toInt() and 0xFF)
        val dstPort = ((buf[udpOffset + 2].toInt() and 0xFF) shl 8) or (buf[udpOffset + 3].toInt() and 0xFF)
        val udpLen = ((buf[udpOffset + 4].toInt() and 0xFF) shl 8) or (buf[udpOffset + 5].toInt() and 0xFF)
        if (dstPort != 53) return null
        if (udpLen < 8 || udpOffset + udpLen > totalLen) return null
        val payloadOffset = udpOffset + 8
        val payloadLen = udpLen - 8
        if (payloadLen < 12) return null
        return UdpDnsPacket(
            isIpv6 = isIpv6,
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = buf.copyOfRange(payloadOffset, payloadOffset + payloadLen),
        )
    }

    fun parseDnsQuery(buf: ByteArray): DnsQuery? {
        val len = buf.size
        if (len < 12) return null
        val id = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
        val flags = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
        val qr = (flags ushr 15) and 1
        val opcode = (flags ushr 11) and 0xF
        val qdcount = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
        if (qr != 0 || opcode != 0 || qdcount != 1) return null
        val rd = (flags and 0x0100) != 0

        var pos = 12
        val sb = StringBuilder()
        var totalNameLen = 0
        while (true) {
            if (pos >= len) return null
            val labelLen = buf[pos].toInt() and 0xFF
            if (labelLen == 0) {
                pos++
                break
            }
            if ((labelLen and 0xC0) == 0xC0 || labelLen > 63) return null
            pos++
            if (pos + labelLen > len) return null
            if (totalNameLen + labelLen + 1 > 255) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                sb.append((buf[pos + i].toInt() and 0xFF).toChar())
            }
            totalNameLen += labelLen + 1
            pos += labelLen
        }
        if (pos + 4 > len) return null
        val qtype = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
        val qclass = ((buf[pos + 2].toInt() and 0xFF) shl 8) or (buf[pos + 3].toInt() and 0xFF)
        pos += 4

        return DnsQuery(
            id = id,
            rd = rd,
            qname = sb.toString().lowercase(),
            qtype = qtype,
            qclass = qclass,
            questionBytes = buf.copyOfRange(12, pos),
        )
    }

    /**
     * Builds a sinkholed DNS answer:
     * - A (1) -> 0.0.0.0 with TTL 30s
     * - AAAA (28) -> :: with TTL 30s
     * - HTTPS/SVCB (65) & all others -> NXDOMAIN (RCODE 3) so Chrome DoH/ECH fails closed immediately.
     */
    fun buildBlockedDnsResponse(query: DnsQuery): ByteArray {
        val baseFlags = if (query.rd) 0x8180 else 0x8080
        return when (query.qtype) {
            1 -> assembleDnsResponse(query.id, baseFlags, query.questionBytes, buildZeroAAnswer())
            28 -> assembleDnsResponse(query.id, baseFlags, query.questionBytes, buildZeroAAAAAnswer())
            else -> assembleDnsResponse(query.id, baseFlags or 0x0003, query.questionBytes, null)
        }
    }

    private fun assembleDnsResponse(id: Int, flags: Int, question: ByteArray, answer: ByteArray?): ByteArray {
        val ancount = if (answer != null) 1 else 0
        val out = ByteArray(12 + question.size + (answer?.size ?: 0))
        out[0] = (id ushr 8).toByte()
        out[1] = (id and 0xFF).toByte()
        out[2] = (flags ushr 8).toByte()
        out[3] = (flags and 0xFF).toByte()
        out[4] = 0; out[5] = 1
        out[6] = 0; out[7] = ancount.toByte()
        out[8] = 0; out[9] = 0
        out[10] = 0; out[11] = 0
        question.copyInto(out, 12)
        answer?.copyInto(out, 12 + question.size)
        return out
    }

    private fun buildZeroAAnswer(): ByteArray = byteArrayOf(
        0xC0.toByte(), 0x0C, 0x00, 0x01, 0x00, 0x01,
        0x00, 0x00, 0x00, 0x1E, 0x00, 0x04,
        0x00, 0x00, 0x00, 0x00,
    )

    private fun buildZeroAAAAAnswer(): ByteArray = byteArrayOf(
        0xC0.toByte(), 0x0C, 0x00, 0x1C, 0x00, 0x01,
        0x00, 0x00, 0x00, 0x1E, 0x00, 0x10,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
    )

    fun buildUdpIpReply(original: UdpDnsPacket, replyDnsPayload: ByteArray): ByteArray {
        return if (original.isIpv6) {
            buildIpv6UdpReply(original, replyDnsPayload)
        } else {
            buildIpv4UdpReply(original, replyDnsPayload)
        }
    }

    private fun buildIpv4UdpReply(original: UdpDnsPacket, replyDnsPayload: ByteArray): ByteArray {
        val udpLen = 8 + replyDnsPayload.size
        val ipTotalLen = 20 + udpLen
        val pkt = ByteArray(ipTotalLen)

        pkt[0] = 0x45
        pkt[2] = (ipTotalLen ushr 8).toByte()
        pkt[3] = (ipTotalLen and 0xFF).toByte()
        pkt[6] = 0x40
        pkt[8] = 64
        pkt[9] = 17
        original.dstIp.copyInto(pkt, 12)
        original.srcIp.copyInto(pkt, 16)
        val ipSum = ipv4Checksum(pkt, 0, 20)
        pkt[10] = (ipSum ushr 8).toByte()
        pkt[11] = (ipSum and 0xFF).toByte()

        pkt[20] = 0; pkt[21] = 53
        pkt[22] = (original.srcPort ushr 8).toByte()
        pkt[23] = (original.srcPort and 0xFF).toByte()
        pkt[24] = (udpLen ushr 8).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        pkt[26] = 0; pkt[27] = 0 // optional for IPv4
        replyDnsPayload.copyInto(pkt, 28)
        return pkt
    }

    private fun buildIpv6UdpReply(original: UdpDnsPacket, replyDnsPayload: ByteArray): ByteArray {
        val udpLen = 8 + replyDnsPayload.size
        val pkt = ByteArray(40 + udpLen)

        pkt[0] = 0x60
        pkt[4] = (udpLen ushr 8).toByte()
        pkt[5] = (udpLen and 0xFF).toByte()
        pkt[6] = 17 // Next Header = UDP
        pkt[7] = 64 // Hop Limit
        original.dstIp.copyInto(pkt, 8)
        original.srcIp.copyInto(pkt, 24)

        val udpOff = 40
        pkt[udpOff] = 0; pkt[udpOff + 1] = 53
        pkt[udpOff + 2] = (original.srcPort ushr 8).toByte()
        pkt[udpOff + 3] = (original.srcPort and 0xFF).toByte()
        pkt[udpOff + 4] = (udpLen ushr 8).toByte()
        pkt[udpOff + 5] = (udpLen and 0xFF).toByte()
        pkt[udpOff + 6] = 0; pkt[udpOff + 7] = 0
        replyDnsPayload.copyInto(pkt, udpOff + 8)

        // RFC 8200 mandates non-zero UDP checksum for IPv6
        val chk = ipv6UdpChecksum(original.dstIp, original.srcIp, pkt, udpOff, udpLen)
        pkt[udpOff + 6] = (chk ushr 8).toByte()
        pkt[udpOff + 7] = (chk and 0xFF).toByte()
        return pkt
    }

    fun ipv4Checksum(buf: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        while (i < offset + length - 1) {
            sum += ((buf[i].toLong() and 0xFF) shl 8) or (buf[i + 1].toLong() and 0xFF)
            i += 2
        }
        if ((length and 1) != 0) {
            sum += (buf[offset + length - 1].toLong() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun ipv6UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLen: Int,
    ): Int {
        var sum = 0L
        for (i in 0 until 16 step 2) {
            sum += ((srcIp[i].toLong() and 0xFF) shl 8) or (srcIp[i + 1].toLong() and 0xFF)
            sum += ((dstIp[i].toLong() and 0xFF) shl 8) or (dstIp[i + 1].toLong() and 0xFF)
        }
        sum += (udpLen ushr 16) and 0xFFFF
        sum += udpLen and 0xFFFF
        sum += 17L // Next Header = UDP

        var i = udpOffset
        val end = udpOffset + udpLen
        while (i < end - 1) {
            sum += ((udpSegment[i].toLong() and 0xFF) shl 8) or (udpSegment[i + 1].toLong() and 0xFF)
            i += 2
        }
        if ((udpLen and 1) != 0) {
            sum += (udpSegment[end - 1].toLong() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val res = (sum.inv() and 0xFFFF).toInt()
        return if (res == 0) 0xFFFF else res
    }
}
