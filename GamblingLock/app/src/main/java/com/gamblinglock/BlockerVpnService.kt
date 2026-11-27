package com.gamblinglock

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * A local DNS filter. Only DNS traffic enters the tunnel. Lookups for gambling
 * domains (and their subdomains) get "does not exist"; everything else is
 * forwarded to 1.1.1.1 untouched.
 */
class BlockerVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private val pool = Executors.newCachedThreadPool()
    private var blocked: Set<String> = emptySet()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (tun == null) begin()
        return START_STICKY
    }

    private fun begin() {
        blocked = assets.open("blocklist.txt").bufferedReader().readLines()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toSet()
        tun = Builder()
            .setSession("Gambling Lock")
            .addAddress("10.111.0.2", 32)
            .addDnsServer("10.111.0.1")
            .addRoute("10.111.0.1", 32)
            .setBlocking(true)
            .establish() ?: return
        Thread { loop() }.start()
    }

    private fun loop() {
        val fd = tun?.fileDescriptor ?: return
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)
        val buf = ByteArray(32767)
        while (true) {
            val n = try { input.read(buf) } catch (e: IOException) { break }
            if (n < 0) break
            if (n == 0) continue
            val pkt = buf.copyOf(n)
            pool.execute { try { handle(pkt, output) } catch (e: Exception) { } }
        }
    }

    private fun handle(p: ByteArray, out: FileOutputStream) {
        if (p.size < 28 || (p[0].toInt() shr 4) != 4 || p[9].toInt() != 17) return
        val ihl = (p[0].toInt() and 0x0F) * 4
        if (p.size < ihl + 8) return
        val dport = ((p[ihl + 2].toInt() and 0xFF) shl 8) or (p[ihl + 3].toInt() and 0xFF)
        if (dport != 53) return
        val dns = p.copyOfRange(ihl + 8, p.size)
        if (dns.size < 12) return

        val q = questionName(dns)
        val reply: ByteArray = if (q != null && isBlocked(q.first)) {
            val r = dns.copyOf(minOf(q.second, dns.size))
            r[2] = 0x81.toByte()   // response, recursion desired
            r[3] = 0x83.toByte()   // recursion available, NXDOMAIN
            for (i in 6..11) r[i] = 0
            r
        } else {
            forward(dns) ?: return
        }

        val total = 28 + reply.size
        val o = ByteArray(total)
        o[0] = 0x45
        o[2] = (total shr 8).toByte(); o[3] = total.toByte()
        o[6] = 0x40; o[8] = 64; o[9] = 17
        System.arraycopy(p, 16, o, 12, 4)   // source = who was asked
        System.arraycopy(p, 12, o, 16, 4)   // destination = who asked
        val cs = checksum(o, 0, 20)
        o[10] = (cs shr 8).toByte(); o[11] = cs.toByte()
        o[20] = 0; o[21] = 53
        o[22] = p[ihl]; o[23] = p[ihl + 1]
        val ul = 8 + reply.size
        o[24] = (ul shr 8).toByte(); o[25] = ul.toByte()
        System.arraycopy(reply, 0, o, 28, reply.size)
        synchronized(out) { out.write(o) }
    }

    private fun questionName(d: ByteArray): Pair<String, Int>? {
        var i = 12
        val sb = StringBuilder()
        while (i < d.size) {
            val len = d[i].toInt() and 0xFF
            if (len == 0) return sb.toString().lowercase() to (i + 1 + 4)
            if (len >= 0xC0 || i + 1 + len > d.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(d, i + 1, len, Charsets.US_ASCII))
            i += len + 1
        }
        return null
    }

    private fun isBlocked(name: String): Boolean {
        val labels = name.split('.')
        for (k in labels.indices) {
            if (blocked.contains(labels.subList(k, labels.size).joinToString("."))) return true
        }
        return false
    }

    private fun forward(dns: ByteArray): ByteArray? = try {
        DatagramSocket().use { s ->
            protect(s)
            s.soTimeout = 3000
            s.connect(InetAddress.getByName("1.1.1.1"), 53)
            s.send(DatagramPacket(dns, dns.size))
            val rb = ByteArray(4096)
            val rp = DatagramPacket(rb, rb.size)
            s.receive(rp)
            rb.copyOf(rp.length)
        }
    } catch (e: Exception) { null }

    private fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i < off + len) {
            sum += (((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)).toLong()
            i += 2
        }
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    override fun onDestroy() {
        try { tun?.close() } catch (e: Exception) { }
        tun = null
        pool.shutdownNow()
        super.onDestroy()
    }
}
