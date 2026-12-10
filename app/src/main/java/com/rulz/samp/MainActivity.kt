package com.rulz.samp

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private val servers = mutableListOf<String>()
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var prefs: SharedPreferences
    private lateinit var etNick: EditText
    private lateinit var etServer: EditText
    private lateinit var tvStatus: TextView
    private lateinit var lv: ListView
    private var selected = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("rulz", Context.MODE_PRIVATE)
        etNick = findViewById(R.id.etNick)
        etServer = findViewById(R.id.etServer)
        tvStatus = findViewById(R.id.tvStatus)
        lv = findViewById(R.id.lvServers)

        etNick.setText(prefs.getString("nick", ""))
        servers.addAll(prefs.getStringSet("servers", emptySet())!!.sorted())

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, servers)
        lv.adapter = adapter

        lv.setOnItemClickListener { _, _, pos, _ ->
            selected = pos
            lv.setItemChecked(pos, true)
            checkServer(servers[pos])
        }
        lv.setOnItemLongClickListener { _, _, pos, _ ->
            servers.removeAt(pos)
            selected = -1
            lv.clearChoices()
            saveServers()
            adapter.notifyDataSetChanged()
            true
        }

        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            val s = etServer.text.toString().trim()
            if (s.isEmpty()) return@setOnClickListener
            if (!servers.contains(s)) servers.add(s)
            saveServers()
            adapter.notifyDataSetChanged()
            etServer.setText("")
        }

        findViewById<Button>(R.id.btnPlay).setOnClickListener { play() }
    }

    private fun saveServers() {
        prefs.edit().putStringSet("servers", servers.toSet()).apply()
    }

    private fun play() {
        val nick = etNick.text.toString().trim()
        if (nick.isEmpty()) {
            Toast.makeText(this, "Isi nickname dulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (selected !in servers.indices) {
            Toast.makeText(this, "Pilih server dulu", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putString("nick", nick).apply()

        // TODO: di sini modul native (RakNet/SA-MP client) dimuat ke game.
        // Untuk saat ini launcher hanya membuka GTA SA milik pemain.
        val intent = packageManager.getLaunchIntentForPackage("com.rockstargames.gtasa")
        if (intent == null) {
            Toast.makeText(this, "GTA San Andreas belum terpasang", Toast.LENGTH_LONG).show()
            return
        }
        intent.putExtra("rulz_nick", nick)
        intent.putExtra("rulz_server", servers[selected])
        startActivity(intent)
    }

    private fun checkServer(addr: String) {
        tvStatus.text = "Mengecek $addr ..."
        thread {
            val result = try {
                queryInfo(addr)
            } catch (e: Exception) {
                "Offline / tidak merespons"
            }
            runOnUiThread { tvStatus.text = result }
        }
    }

    // Query protokol SA-MP (UDP, opcode 'i')
    private fun queryInfo(addr: String): String {
        val parts = addr.split(":")
        val host = parts[0]
        val port = parts.getOrNull(1)?.toIntOrNull() ?: 7777
        val ip = InetAddress.getAllByName(host).first { it is Inet4Address }

        val req = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
        req.put("SAMP".toByteArray(Charsets.US_ASCII))
        req.put(ip.address)
        req.putShort(port.toShort())
        req.put('i'.code.toByte())

        DatagramSocket().use { sock ->
            sock.soTimeout = 2500
            val start = System.currentTimeMillis()
            sock.send(DatagramPacket(req.array(), req.capacity(), ip, port))
            val buf = ByteArray(1024)
            val pkt = DatagramPacket(buf, buf.size)
            sock.receive(pkt)
            val ping = System.currentTimeMillis() - start

            val r = ByteBuffer.wrap(buf, 0, pkt.length).order(ByteOrder.LITTLE_ENDIAN)
            r.position(11)
            r.get() // password flag
            val players = r.short.toInt() and 0xFFFF
            val max = r.short.toInt() and 0xFFFF
            val len = r.int
            val nameBytes = ByteArray(len)
            r.get(nameBytes)
            val name = String(nameBytes, Charsets.ISO_8859_1)
            return "$name\nPemain: $players/$max  •  Ping: ${ping}ms"
        }
    }
}
